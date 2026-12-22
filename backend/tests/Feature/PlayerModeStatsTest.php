<?php

namespace Tests\Feature;

use App\Domains\Minecraft\Services\MinecraftSkinService;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\File;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Facades\Storage;
use Illuminate\Testing\TestResponse;
use PHPUnit\Framework\Attributes\TestWith;
use Tests\Feature\Concerns\ClanFixtures;
use Tests\TestCase;

final class PlayerModeStatsTest extends TestCase
{
    use ClanFixtures;
    use RefreshDatabase;

    private const DISCORD_ID = '12345678901234567890';

    protected function setUp(): void
    {
        parent::setUp();
        config([
            'services.minecraft.server_key' => 'stats-game-key',
            'services.discord.bot_key' => 'stats-bot-key',
            'app.frontend_url' => 'https://mc-apex.ru',
        ]);
        Cache::flush();
        Http::preventStrayRequests();
        Http::fake(['*' => Http::response([], 404)]);
    }

    private function send(string $mode, array $players): TestResponse
    {
        return $this->postJson('/api/minecraft/stats', compact('mode', 'players'), ['X-Minecraft-Server-Key' => 'stats-game-key']);
    }

    private function card(string $query): TestResponse
    {
        return $this->getJson('/api/discord/players/stats?'.$query, ['X-Discord-Bot-Key' => 'stats-bot-key']);
    }

    public function test_stat_endpoints_require_their_own_keys_and_advertise_capability(): void
    {
        $this->postJson('/api/minecraft/stats', [])->assertForbidden();
        $this->getJson('/api/discord/players/stats?q=Nobody')->assertForbidden();
        $this->postJson('/api/minecraft/stats', [], ['X-Minecraft-Server-Key' => 'wrong'])->assertForbidden();
        $this->getJson('/api/discord/players/stats?q=Nobody', ['X-Discord-Bot-Key' => 'wrong'])->assertForbidden();
        $this->getJson('/api/discord/meta', ['X-Discord-Bot-Key' => 'stats-bot-key'])
            ->assertOk()->assertJsonFragment(['stats']);
        $this->card('q=Nobody')->assertOk()->assertExactJson(['found' => false]);
        $this->card('')->assertBadRequest()->assertJsonPath('error.code', 'validation');
        $this->card('q=Nobody&discord_id='.self::DISCORD_ID)->assertBadRequest();
    }

    public function test_absolute_upserts_preserve_missing_keys_and_resolve_before_registration(): void
    {
        $payload = [['minecraft_username' => 'FuturePlayer', 'stats' => ['wins' => 12, 'losses' => 7]]];
        $this->send('duels', $payload)->assertOk()->assertExactJson(['saved' => 1]);
        $this->send('duels', $payload)->assertOk()->assertExactJson(['saved' => 1]);
        $this->send('duels', [['minecraft_username' => 'FUTUREPLAYER', 'stats' => ['wins' => 14]]])->assertOk();
        $this->assertDatabaseCount('minecraft_player_stats', 2);
        $this->assertDatabaseHas('minecraft_player_stats', ['minecraft_username' => 'futureplayer', 'key' => 'wins', 'value' => 14]);
        $this->assertDatabaseHas('minecraft_player_stats', ['minecraft_username' => 'futureplayer', 'key' => 'losses', 'value' => 7]);
        $user = User::factory()->create(['username' => 'SiteName', 'minecraft_username' => 'FuturePlayer', 'discord_id' => self::DISCORD_ID]);

        foreach (['q=sitename', 'q=FUTUREPLAYER', 'discord_id='.self::DISCORD_ID] as $query) {
            $this->card($query)->assertOk()->assertJsonPath('player.id', $user->id)
                ->assertJsonPath('stats.duels.wins', 14)->assertJsonPath('stats.duels.losses', 7)
                ->assertJsonPath('stats.duels.best_streak', null)->assertJsonPath('stats.ranked', null);
        }
    }

    public function test_empty_card_has_null_modes_and_current_visibility_is_enforced(): void
    {
        $user = User::factory()->create(['minecraft_username' => null]);
        $this->card('q='.$user->username)->assertOk()
            ->assertJsonPath('player.skin_url', null)->assertJsonPath('player.donate', null)
            ->assertJsonPath('player.custom_roles', [])->assertJsonPath('player.clan', null)
            ->assertJsonPath('stats', ['duels' => null, 'buildffa' => null, 'speedbridge' => null, 'clanwars' => null, 'ranked' => null]);
        $user->update(['profile_visibility' => 'private']);
        $this->card('q='.$user->username)->assertOk()->assertExactJson([
            'found' => true, 'visible' => false, 'player' => ['username' => $user->username],
        ]);
    }

    public function test_clan_power_and_place_match_the_public_power_leaderboard(): void
    {
        $funny = $this->clan(attributes: ['name' => 'Funny Group', 'tag' => 'FG', 'power' => 309]);
        for ($i = 0; $i < 8; $i++) {
            $this->clan(attributes: ['power' => 100 + $i]);
        }
        $player = User::factory()->create(['minecraft_username' => 'GoatOfficer']);
        $goats = $this->clan(attributes: ['name' => 'Goats', 'tag' => 'GOAT', 'power' => 53]);
        $this->member($goats, $player, 'officer');
        $goats->fresh()->update(['power' => 53]);
        $tied = $this->clan(attributes: ['power' => 53]);
        $banned = $this->clan(attributes: ['power' => 999, 'is_banned' => true]);
        $frozen = $this->clan(attributes: ['power' => 1000]);
        $frozen->forceFill(['frozen_at' => now()])->save();
        $zero = $this->clan(attributes: ['power' => 0]);

        $this->card('q=GoatOfficer')->assertOk()->assertJsonPath('player.clan', [
            'name' => 'Goats', 'tag' => 'GOAT', 'role' => 'officer', 'avatar_url' => null, 'power' => 53, 'place' => 10,
        ]);
        $this->card('q='.$funny->leader->username)->assertOk()
            ->assertJsonPath('player.clan.power', 309)->assertJsonPath('player.clan.place', 1);
        $this->card('q='.$tied->leader->username)->assertOk()
            ->assertJsonPath('player.clan.power', 53)->assertJsonPath('player.clan.place', 11);
        $this->card('q='.$zero->leader->username)->assertOk()
            ->assertJsonPath('player.clan.power', 0)->assertJsonPath('player.clan.place', 12);
        $this->card('q='.$banned->leader->username)->assertOk()->assertJsonPath('player.clan', null);
        $this->card('q='.$frozen->leader->username)->assertOk()->assertJsonPath('player.clan', null);

        $listed = $this->getJson('/api/clans?sort=power')->assertOk()->json('data');
        $this->assertSame(
            [309, 107, 106, 105, 104, 103, 102, 101, 100, 53, 53, 0],
            array_column($listed, 'power'),
        );
        $this->assertSame($goats->id, $listed[9]['id']);
        $this->assertSame(10, $listed[9]['position']);
        $this->assertSame($tied->id, $listed[10]['id']);
    }

    public function test_clan_avatar_is_the_same_absolute_url_as_the_public_clan_list(): void
    {
        $leader = User::factory()->create();
        $clan = $this->clan($leader, ['avatar' => 'clans/1/avatar-test.webp']);
        $card = $this->card('q='.$leader->username)->assertOk();
        $url = $card->json('player.clan.avatar_url');

        $this->assertSame(url('/storage/clans/1/avatar-test.webp'), $url);
        $listed = $this->getJson('/api/clans')->assertOk()->json('data');
        $this->assertSame($url, collect($listed)->firstWhere('id', $clan->id)['avatar_url']);
    }

    public function test_rankings_include_unregistered_players_and_sort_times_ascending(): void
    {
        $user = User::factory()->create(['minecraft_username' => 'RankedPlayer']);
        foreach ([
            ['duels', ['wins' => 10], ['wins' => 20]],
            ['buildffa', ['kills' => 10], ['kills' => 20]],
            ['clanwars', ['wins' => 10], ['wins' => 20]],
            ['ranked', ['elo' => 10], ['elo' => 20]],
            ['speedbridge', ['record_ms' => 1000], ['record_ms' => 2000]],
        ] as [$mode, $one, $two]) {
            $this->send($mode, [
                ['minecraft_username' => 'RankedPlayer', 'stats' => $one],
                ['minecraft_username' => 'NoSiteAccount', 'stats' => $two],
            ])->assertOk();
        }

        $this->card('q='.$user->username)->assertOk()->assertJsonPath('stats.duels.top', 2)
            ->assertJsonPath('stats.buildffa.top', 2)->assertJsonPath('stats.clanwars.top', 2)
            ->assertJsonPath('stats.ranked.top', 2)->assertJsonPath('stats.speedbridge.top', 1);
    }

    public function test_rankings_survive_a_serialized_cache_with_objects_disallowed(): void
    {
        $one = User::factory()->create(['minecraft_username' => 'CacheOne']);
        $two = User::factory()->create(['minecraft_username' => 'CacheTwo']);
        $this->send('duels', [
            ['minecraft_username' => 'CacheOne', 'stats' => ['wins' => 10]],
            ['minecraft_username' => 'CacheTwo', 'stats' => ['wins' => 20]],
        ])->assertOk();
        $path = sys_get_temp_dir().'/apex-stats-cache-'.bin2hex(random_bytes(6));
        config([
            'cache.stores.stats-regression' => ['driver' => 'file', 'path' => $path],
            'cache.serializable_classes' => false,
        ]);
        Cache::setDefaultDriver('stats-regression');

        try {
            $this->card('q='.$one->username)->assertOk()->assertJsonPath('stats.duels.top', 2);
            $this->card('q='.$two->username)->assertOk()->assertJsonPath('stats.duels.top', 1);
        } finally {
            Cache::setDefaultDriver('array');
            Cache::purge('stats-regression');
            File::deleteDirectory($path);
        }
    }

    public function test_missing_ranking_metric_has_no_position_and_real_zero_is_preserved(): void
    {
        $user = User::factory()->create(['minecraft_username' => 'NoWinsYet']);
        $this->send('duels', [['minecraft_username' => 'NoWinsYet', 'stats' => ['losses' => 0]]])->assertOk();

        $this->card('q='.$user->username)->assertOk()->assertJsonPath('stats.duels.losses', 0)
            ->assertJsonPath('stats.duels.wins', null)->assertJsonPath('stats.duels.top', null);
    }

    public function test_response_cache_expires_after_one_minute(): void
    {
        $this->freezeTime();
        $user = User::factory()->create(['minecraft_username' => 'CachedPlayer']);
        $this->send('duels', [['minecraft_username' => 'CachedPlayer', 'stats' => ['wins' => 3]]])->assertOk();
        $this->card('q='.$user->username)->assertJsonPath('stats.duels.wins', 3);
        $this->send('duels', [['minecraft_username' => 'CachedPlayer', 'stats' => ['wins' => 4]]])->assertOk();
        $this->card('q='.$user->username)->assertJsonPath('stats.duels.wins', 3);
        $this->travel(61)->seconds();
        $this->card('q='.$user->username)->assertJsonPath('stats.duels.wins', 4);
    }

    public function test_skin_texture_is_public_and_donation_uses_highest_active_donate_rank(): void
    {
        Storage::fake('local');
        $user = User::factory()->create(['minecraft_username' => 'SkinPlayer']);
        $image = imagecreatetruecolor(64, 64);
        ob_start();
        imagepng($image);
        $png = ob_get_clean();
        app(MinecraftSkinService::class)->saveCustom($user, $png, 'classic');
        DB::table('server_rank_grants')->insert([
            ['user_id' => $user->id, 'rank' => 'vip', 'source' => 'admin', 'expires_at' => null, 'created_at' => now(), 'updated_at' => now()],
            ['user_id' => $user->id, 'rank' => 'mvp', 'source' => 'admin', 'expires_at' => null, 'created_at' => now(), 'updated_at' => now()],
            ['user_id' => $user->id, 'rank' => 'legend', 'source' => 'admin', 'expires_at' => now()->subDay(), 'created_at' => now(), 'updated_at' => now()],
        ]);

        $card = $this->card('q='.$user->username)->assertOk()->assertJsonPath('player.donate.name', 'MVP');
        $url = $card->json('player.skin_url');
        $this->assertSame('https://mc-apex.ru/api/players/'.$user->username.'/skin', $url);
        $response = $this->get(parse_url($url, PHP_URL_PATH))->assertOk()->assertHeader('Content-Type', 'image/png');
        $this->assertSame($png, file_get_contents($response->baseResponse->getFile()->getPathname()));
        $this->assertSame([64, 64], array_slice(getimagesizefromstring($png), 0, 2));
    }

    public function test_unknown_mode_is_a_machine_readable_error(): void
    {
        $this->send('unknown', [])->assertUnprocessable()->assertJsonPath('error.code', 'unknown_mode');
    }

    #[TestWith([-1])]
    #[TestWith([1.5])]
    #[TestWith(['12'])]
    #[TestWith([true])]
    #[TestWith([null])]
    public function test_stats_reject_invalid_integers(mixed $value): void
    {
        $this->send('duels', [['minecraft_username' => 'ValidPlayer', 'stats' => ['wins' => $value]]])->assertUnprocessable();
        $this->assertDatabaseCount('minecraft_player_stats', 0);
    }

    public function test_batches_are_validated_atomically_and_unknown_keys_cannot_be_stored(): void
    {
        $this->send('duels', [
            ['minecraft_username' => 'ValidPlayer', 'stats' => ['wins' => 5]],
            ['minecraft_username' => 'OtherPlayer', 'stats' => ['kills' => 1]],
        ])->assertUnprocessable();
        $this->send('duels', [['minecraft_username' => 'Bad/Nickname', 'stats' => ['wins' => 1]]])->assertUnprocessable();
        $this->send('duels', array_fill(0, 201, ['minecraft_username' => 'ValidPlayer', 'stats' => ['wins' => 1]]))->assertUnprocessable();
        $this->assertDatabaseCount('minecraft_player_stats', 0);
    }
}
