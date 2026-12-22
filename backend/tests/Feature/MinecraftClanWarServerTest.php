<?php

namespace Tests\Feature;

use App\Domains\Clan\Models\ClanWar;
use App\Domains\Clan\Services\ClanElo;
use App\Domains\Clan\Services\ClanWarPlayerStats;
use App\Domains\Core\Models\SiteSetting;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Cache;
use Tests\Feature\Concerns\ClanFixtures;
use Tests\TestCase;

/**
 * Клановые войны с игрового сервера: лидер видит принятые войны,
 * итог матча закрывает ClanWar.
 */
class MinecraftClanWarServerTest extends TestCase
{
    use ClanFixtures;
    use RefreshDatabase;

    private const KEY = 'test-server-key';

    protected function setUp(): void
    {
        parent::setUp();

        config(['services.minecraft.server_key' => self::KEY]);
    }

    private function server()
    {
        return $this->withHeaders(['X-Minecraft-Server-Key' => self::KEY]);
    }

    /** @return array{0: ClanWar, 1: User, 2: User} */
    private function acceptedWar(): array
    {
        $a = $this->user(['minecraft_username' => 'LeaderA']);
        $b = $this->user(['minecraft_username' => 'LeaderB']);
        $clanA = $this->clan($a);
        $clanB = $this->clan($b);

        $war = ClanWar::create([
            'challenger_clan_id' => $clanA->id,
            'opponent_clan_id' => $clanB->id,
            'created_by' => $a->id,
            'status' => 'accepted',
        ]);

        return [$war, $a, $b];
    }

    public function test_leader_sees_accepted_wars_of_his_clan(): void
    {
        [$war] = $this->acceptedWar();

        $this->server()->getJson('/api/minecraft/clan-wars?leader=LeaderB')
            ->assertOk()
            ->assertJsonPath('wars.0.id', $war->id)
            ->assertJsonPath('wars.0.my_side', 'opponent')
            ->assertJsonPath('wars.0.challenger.leader', 'LeaderA');
    }

    public function test_plain_member_sees_nothing(): void
    {
        [$war, $a] = $this->acceptedWar();
        $member = $this->user(['minecraft_username' => 'Rank']);
        $this->member($war->challenger, $member);

        $this->server()->getJson('/api/minecraft/clan-wars?leader=Rank')
            ->assertOk()
            ->assertJsonCount(0, 'wars');
    }

    public function test_game_member_can_find_accepted_war_without_being_an_officer(): void
    {
        [$war] = $this->acceptedWar();
        $player = $this->user(['minecraft_username' => 'Rank']);
        $this->member($war->challenger, $player);

        $this->server()->getJson('/api/minecraft/clan-wars?player=Rank&war='.$war->id)
            ->assertOk()
            ->assertJsonPath('wars.0.id', $war->id)
            ->assertJsonPath('wars.0.my_side', 'challenger');
        $this->server()->getJson('/api/minecraft/clan-wars?player=Nobody&war='.$war->id)
            ->assertOk()->assertJsonCount(0, 'wars');
    }

    public function test_ready_override_is_limited_to_the_configured_war_and_member(): void
    {
        [$war, $player] = $this->acceptedWar();
        $other = $war->replicate();
        $other->save();
        SiteSetting::set('minecraft_clan_war_ready_overrides', [$war->id => [$player->id]], 'json', 'minecraft');

        $this->server()->getJson('/api/minecraft/clan-wars?player='.$player->minecraft_username.'&war='.$war->id)
            ->assertOk()->assertJsonPath('wars.0.challenger.eligible_members', [$player->minecraft_username])
            ->assertJsonPath('wars.0.opponent.eligible_members', []);
        $this->server()->getJson('/api/minecraft/clan-wars?player='.$player->minecraft_username.'&war='.$other->id)
            ->assertOk()->assertJsonPath('wars.0.challenger.eligible_members', []);

        $war->challenger->forceFill(['frozen_at' => now()])->save();
        $this->server()->getJson('/api/minecraft/clan-wars?player='.$player->minecraft_username.'&war='.$war->id)
            ->assertOk()->assertJsonPath('wars.0.challenger.eligible_members', []);
    }

    public function test_admin_can_admit_a_guest_for_one_side_and_guest_earns_no_rating_points(): void
    {
        [$war, , $opponent] = $this->acceptedWar();
        $guest = $this->user(['minecraft_username' => 'Guest']);
        $base = "/api/minecraft/clan-wars/{$war->id}";
        $allow = ['action' => 'allow', 'player' => 'Guest', 'side' => 'red', 'actor' => 'CONSOLE'];

        $this->postJson($base.'/admissions', $allow)->assertForbidden();
        $this->server()->postJson($base.'/admissions', [...$allow, 'player' => $opponent->minecraft_username])
            ->assertUnprocessable();
        $this->server()->postJson($base.'/admissions', $allow)
            ->assertOk()->assertJsonPath('admissions.0.player', 'Guest');
        $this->server()->getJson('/api/minecraft/clan-wars?player=guest')
            ->assertOk()->assertJsonPath('wars.0.id', $war->id)
            ->assertJsonPath('wars.0.my_side', 'challenger')
            ->assertJsonPath('wars.0.challenger.guests', ['Guest'])
            ->assertJsonPath('wars.0.challenger.eligible_members', ['Guest']);

        $this->server()->postJson($base.'/admissions', [...$allow, 'action' => 'revoke'])
            ->assertOk()->assertJsonCount(0, 'admissions');
        $this->server()->getJson('/api/minecraft/clan-wars?player=Guest')
            ->assertOk()->assertJsonCount(0, 'wars');

        $this->server()->postJson($base.'/admissions', $allow)->assertOk();
        $result = [
            'challenger_score' => 1,
            'opponent_score' => 0,
            'mode' => 'bedwars',
            'wins_to_finish' => 1,
            'finish' => 'target',
            'games' => [['name' => 'bw_cw', 'winner' => 'challenger']],
            'roster' => ['challenger' => ['Guest'], 'opponent' => [$opponent->minecraft_username]],
        ];
        $this->server()->postJson($base.'/result', $result)->assertOk();
        $this->server()->postJson($base.'/result', $result)->assertOk();
        $this->assertDatabaseHas('clan_war_participants', [
            'user_id' => $guest->id,
            'clan_war_id' => $war->id,
            'clan_id' => $war->challenger_clan_id,
            'is_guest' => true,
        ]);
        $this->assertSame(0, $guest->fresh()->rating_points);
        $this->assertSame(3, $opponent->fresh()->rating_points);
        $this->server()->postJson($base.'/admissions', $allow)->assertUnprocessable();
    }

    public function test_bedwars_series_records_actual_participants_and_can_retry_submission(): void
    {
        [$war] = $this->acceptedWar();
        $a = $this->user(['minecraft_username' => 'FighterA']);
        $b = $this->user(['minecraft_username' => 'FighterB']);
        $this->member($war->challenger, $a);
        $this->member($war->opponent, $b);
        $war->participants()->create(['user_id' => $war->created_by, 'clan_id' => $war->challenger_clan_id]);
        $result = [
            'challenger_score' => 2,
            'opponent_score' => 1,
            'mode' => 'bedwars',
            'wins_to_finish' => 2,
            'finish' => 'target',
            'roster' => ['challenger' => ['FighterA'], 'opponent' => ['FighterB']],
            'games' => [
                ['name' => 'bw_cw', 'winner' => 'challenger'],
                ['name' => 'bw_cw', 'winner' => 'opponent'],
                ['name' => 'bw_cw', 'winner' => 'challenger'],
            ],
        ];

        $url = "/api/minecraft/clan-wars/{$war->id}/result";
        $this->server()->postJson($url, array_merge($result, ['challenger_score' => 1]))
            ->assertUnprocessable();
        $this->server()->postJson($url, $result)->assertOk()->assertJsonPath('war.status', 'completed');
        $this->server()->postJson($url, $result)->assertOk();
        $this->assertSame(1, $war->challenger->fresh()->wins);
        $this->assertEqualsCanonicalizing([$a->id, $b->id], $war->participants()->pluck('user_id')->all());
    }

    public function test_duel_result_retries_are_idempotent_and_publish_only_actual_participants(): void
    {
        [$war, $a, $b] = $this->acceptedWar();
        $war->participants()->create(['user_id' => $a->id, 'clan_id' => $war->challenger_clan_id]);
        $war->participants()->create(['user_id' => $b->id, 'clan_id' => $war->opponent_clan_id]);
        $result = ['challenger_score' => 3, 'opponent_score' => 1, 'mode' => 'duels'];
        $url = "/api/minecraft/clan-wars/{$war->id}/result";

        $this->server()->postJson($url, $result)->assertOk();
        $this->server()->postJson($url, $result)->assertOk();

        $this->assertDatabaseHas('minecraft_player_stats', [
            'minecraft_username' => 'leadera', 'mode' => 'clanwars', 'key' => 'wins', 'value' => 1,
        ]);
        $this->assertDatabaseHas('minecraft_player_stats', [
            'minecraft_username' => 'leaderb', 'mode' => 'clanwars', 'key' => 'losses', 'value' => 1,
        ]);
        $this->assertSame(1, $war->challenger->fresh()->wins);
        $this->server()->postJson($url, array_merge($result, ['challenger_score' => 4]))->assertUnprocessable();
        app(ClanWarPlayerStats::class)->backfill();
        $this->assertDatabaseCount('minecraft_player_stats', 8);
    }

    public function test_personal_kills_mvps_and_elo_are_idempotent_and_exclude_outsiders(): void
    {
        [$war, $a, $b] = $this->acceptedWar();
        $result = [
            'challenger_score' => 3, 'opponent_score' => 1, 'mode' => 'duels',
            'player_stats' => [
                ['minecraft_username' => 'LeaderA', 'kills' => 7, 'mvps' => 3],
                ['minecraft_username' => 'LeaderB', 'kills' => 4, 'mvps' => 1],
            ],
        ];
        $url = "/api/minecraft/clan-wars/{$war->id}/result";
        $outsider = $this->user(['minecraft_username' => 'Outsider']);
        $invalid = $result;
        $invalid['player_stats'][] = ['minecraft_username' => 'Outsider', 'kills' => 3, 'mvps' => 1];
        $this->server()->postJson($url, $invalid)->assertUnprocessable();
        $this->assertDatabaseMissing('minecraft_player_stats', ['minecraft_username' => 'leadera']);

        $this->server()->postJson($url, $result)->assertOk();
        $this->server()->postJson($url, $result)->assertOk();

        $this->assertDatabaseHas('minecraft_player_stats', [
            'minecraft_username' => 'leadera', 'mode' => 'clanwars', 'key' => 'kills', 'value' => 7,
        ]);
        $this->assertDatabaseHas('minecraft_player_stats', [
            'minecraft_username' => 'leaderb', 'mode' => 'clanwars', 'key' => 'mvps', 'value' => 1,
        ]);
        Cache::forget('discord:clans:elo:v1');
        $elo = app(ClanElo::class);
        $this->assertSame(['elo' => 1016, 'top' => 1], $elo->forClan($war->challenger));
        $this->assertSame(['elo' => 984, 'top' => 2], $elo->forClan($war->opponent));
        config(['services.discord.bot_key' => 'personal-stats-test']);
        $this->getJson('/api/discord/players/stats?q=LeaderA', ['X-Discord-Bot-Key' => 'personal-stats-test'])
            ->assertOk()->assertJsonPath('player.clan.power', (int) $war->challenger->fresh()->power)
            ->assertJsonStructure(['player' => ['clan' => ['power', 'place']]])
            ->assertJsonPath('stats.clanwars.kills', 7)->assertJsonPath('stats.clanwars.mvps', 3);
    }

    public function test_result_completes_war_and_counts_wins(): void
    {
        [$war] = $this->acceptedWar();

        $this->server()->postJson("/api/minecraft/clan-wars/{$war->id}/result", [
            'challenger_score' => 1,
            'opponent_score' => 3,
            'mode' => 'duels',
            'games' => [['name' => 'Boxing', 'winner' => 'opponent'], ['name' => 'Classic', 'winner' => 'challenger']],
        ])->assertOk()->assertJsonPath('war.status', 'completed');

        $war->refresh();
        $this->assertSame($war->opponent_clan_id, $war->winner_clan_id);
        $this->assertStringContainsString('1 : 3', $war->notes);
        $this->assertSame(1, $war->opponent->fresh()->wins);

        $this->server()->postJson("/api/minecraft/clan-wars/{$war->id}/result", [
            'challenger_score' => 1,
            'opponent_score' => 3,
        ])->assertStatus(422);
    }
}
