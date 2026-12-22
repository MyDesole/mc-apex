<?php

namespace Tests\Feature;

use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Cache;
use Tests\TestCase;

class MinecraftModeSnapshotsTest extends TestCase
{
    use RefreshDatabase;

    private const ALICE = '00000000-0000-4000-8000-000000000001';

    private const BOB = '00000000-0000-4000-8000-000000000002';

    private array $headers = ['X-Minecraft-Server-Key' => 'mode-test'];

    protected function setUp(): void
    {
        parent::setUp();
        config(['services.minecraft.server_key' => 'mode-test']);
        Cache::flush();
    }

    private function snapshot(): array
    {
        $bw = fn ($uuid, $name, $wins) => ['uuid' => $uuid, 'name' => $name, 'wins' => $wins, 'losses' => 2, 'games' => $wins + 2, 'kills' => 5, 'final_kills' => 3, 'deaths' => 2, 'final_deaths' => 1, 'beds' => 1];
        $fb = fn ($uuid, $name, $map, $best) => ['uuid' => $uuid, 'name' => $name, 'map' => $map, 'best' => $best, 'attempts24' => 3, 'finishes24' => 2];
        $history = fn ($uuid, $outcome) => ['uuid' => $uuid, 'map' => '32', 'public' => true, 'at' => now()->getTimestampMs(), 'outcome' => $outcome, 'elapsed' => 2000, 'value' => 2000];

        return ['captured_at' => now()->toIso8601String(), 'bedwars' => ['configured' => true, 'online' => 0, 'players' => [$bw(self::ALICE, 'Alice', 8), $bw(self::BOB, 'Bob', 2)], 'arenas' => [['id' => 'amazon', 'name' => 'Amazon', 'teams' => 8, 'team_size' => 2, 'players' => 0, 'max_players' => 16, 'state' => 'waiting']]], 'fastbridge' => ['configured' => true, 'online' => 0, 'tables' => ['current' => [$fb(self::ALICE, 'Alice', '32', 2000), $fb(self::BOB, 'Bob', '32', 1500), $fb(self::ALICE, 'Alice', 'inf', 100), $fb(self::BOB, 'Bob', 'inf', 200)], 'islands' => [$fb(self::ALICE, 'Alice', '32', 1000)], 'classic' => []], 'history' => [$history(self::ALICE, 'AliceFinish'), $history(self::BOB, 'BobFinish')]]];
    }

    public function test_native_queue_counters_do_not_invent_old_match_details(): void
    {
        $owner = User::factory()->create(['minecraft_username' => 'Alice', 'minecraft_uuid' => self::ALICE]);
        $other = User::factory()->create(['minecraft_username' => 'Other', 'minecraft_uuid' => self::BOB]);
        $body = $this->snapshot();
        $body['duels'] = ['configured' => true, 'players' => [['uuid' => self::ALICE, 'name' => 'Alice', 'wins' => 19, 'losses' => 21]]];
        $this->postJson('/api/minecraft/modes/snapshot', $body, $this->headers)->assertOk();
        $this->getJson('/api/players/'.$owner->id.'/duels')->assertOk()->assertJsonPath('server_stats.total.games', 40)->assertJsonPath('server_stats.total.wins', 19)->assertJsonPath('meta.total', 0)->assertJsonCount(0, 'duels');
        $this->getJson('/api/players/'.$other->id.'/duels')->assertOk()->assertJsonPath('server_stats', null);
        $body['duels']['players'] = [];
        $this->postJson('/api/minecraft/modes/snapshot', $body, $this->headers)->assertOk();
    }

    public function test_only_server_can_write_and_empty_native_tables_are_valid(): void
    {
        $body = $this->snapshot();
        $this->postJson('/api/minecraft/modes/snapshot', $body)->assertForbidden();
        $body['bedwars']['players'] = [];
        $body['bedwars']['arenas'] = [];
        $body['fastbridge']['tables'] = [];
        $body['fastbridge']['history'] = [];
        $this->postJson('/api/minecraft/modes/snapshot', $body, $this->headers)->assertOk();
        $this->getJson('/api/minecraft/modes/bedwars')->assertOk()->assertJsonPath('configured', true)->assertJsonPath('summary.players', 0);
    }

    public function test_public_native_rankings_sort_correctly_and_archives_stay_separate(): void
    {
        $this->postJson('/api/minecraft/modes/snapshot', $this->snapshot(), $this->headers)->assertOk();
        $this->getJson('/api/minecraft/modes/bedwars')->assertOk()->assertJsonPath('players.0.name', 'Alice')->assertJsonPath('summary.beds', 2)->assertJsonPath('arenas.0.name', 'Amazon')->assertJsonMissingPath('players.0.uuid');
        $this->getJson('/api/minecraft/modes/fastbridge?distance=32')->assertOk()->assertJsonPath('players.0.name', 'Bob')->assertJsonPath('summary.attempts24', 6)->assertJsonCount(0, 'history');
        $this->getJson('/api/minecraft/modes/fastbridge?distance=inf')->assertOk()->assertJsonPath('players.0.best', 200);
        $this->getJson('/api/minecraft/modes/fastbridge?distance=32&table=islands')->assertOk()->assertJsonPath('players.0.best', 1000)->assertJsonPath('meta.total', 1);
    }

    public function test_hidden_fastbridge_scores_are_filtered_before_public_ranking(): void
    {
        $body = $this->snapshot();
        $hidden = ['uuid' => '00000000-0000-4000-8000-000000000003', 'name' => 'kInGdewieR', 'map' => '32', 'best' => 1, 'attempts24' => 2, 'finishes24' => 1];
        foreach (array_keys($body['fastbridge']['tables']) as $table) {
            $body['fastbridge']['tables'][$table][] = $hidden;
        }
        $this->postJson('/api/minecraft/modes/snapshot', $body, $this->headers)->assertOk();
        $this->getJson('/api/minecraft/modes/fastbridge?distance=32')->assertOk()
            ->assertJsonPath('players.0.name', 'Bob')->assertJsonPath('players.0.place', 1)->assertJsonPath('meta.total', 2);
        $this->getJson('/api/minecraft/modes/fastbridge?distance=32&table=islands')->assertOk()->assertJsonPath('meta.total', 1);
        $this->getJson('/api/minecraft/modes/fastbridge?distance=32&table=classic')->assertOk()->assertJsonCount(0, 'players');
    }

    public function test_detailed_history_is_only_returned_to_its_owner(): void
    {
        $alice = User::factory()->create(['minecraft_username' => 'Alice', 'minecraft_uuid' => self::ALICE]);
        $bob = User::factory()->create(['minecraft_username' => 'Bob', 'minecraft_uuid' => self::BOB]);
        $this->postJson('/api/minecraft/modes/snapshot', $this->snapshot(), $this->headers)->assertOk();
        $url = '/api/minecraft/modes/fastbridge?user='.$alice->id;
        $this->getJson($url)->assertOk()->assertJsonCount(0, 'history');
        $this->actingAs($bob)->getJson($url)->assertOk()->assertJsonCount(0, 'history');
        $this->actingAs($alice)->getJson($url)->assertOk()->assertJsonCount(1, 'history')->assertJsonPath('history.0.outcome', 'AliceFinish')->assertJsonMissingPath('history.0.uuid');
    }

    public function test_default_fastbridge_distance_has_records_and_explicit_empty_distance_is_preserved(): void
    {
        $body = $this->snapshot();
        $body['fastbridge']['tables']['current'] = [
            ['uuid' => self::ALICE, 'name' => 'Alice', 'map' => 'inf', 'best' => 80, 'attempts24' => 2, 'finishes24' => 1],
            ['uuid' => self::BOB, 'name' => 'Bob', 'map' => '16', 'best' => -1, 'attempts24' => 1, 'finishes24' => 0],
        ];
        $this->postJson('/api/minecraft/modes/snapshot', $body, $this->headers)->assertOk();
        $this->getJson('/api/minecraft/modes/fastbridge')->assertOk()
            ->assertJsonPath('distance', 'inf')->assertJsonPath('players.0.name', 'Alice')
            ->assertJsonPath('distances.0.records', 0)->assertJsonFragment(['key' => 'inf', 'label' => 'Бесконечно', 'records' => 1]);
        $this->getJson('/api/minecraft/modes/fastbridge?distance=32')->assertOk()
            ->assertJsonPath('distance', '32')->assertJsonCount(0, 'players')
            ->assertJsonFragment(['key' => 'inf', 'label' => 'Бесконечно', 'records' => 1]);
        $this->getJson('/api/minecraft/modes/fastbridge?table=islands')->assertOk()
            ->assertJsonPath('distance', '32')->assertJsonPath('players.0.best', 1000);
    }

    public function test_buildffa_uses_synced_counters_with_pagination_sorting_and_nullable_legacy_assists(): void
    {
        $this->getJson('/api/minecraft/modes/buildffa')->assertOk()->assertJsonPath('configured', false);
        $user = User::factory()->create(['minecraft_username' => 'P020']);
        $players = [];
        for ($i = 0; $i <= 20; $i++) {
            $stats = ['kills' => $i, 'deaths' => $i * 2, 'best_streak' => 20 - $i, 'killstreak' => 0];
            if ($i > 0) {
                $stats['assists'] = $i;
            }
            $players[] = ['minecraft_username' => sprintf('P%03d', $i), 'stats' => $stats];
        }
        $this->postJson('/api/minecraft/stats', ['mode' => 'buildffa', 'players' => $players], $this->headers)->assertOk();
        $this->getJson('/api/minecraft/modes/buildffa?user='.$user->id)->assertOk()
            ->assertJsonPath('configured', true)->assertJsonPath('summary.players', 21)
            ->assertJsonPath('summary.kills', 210)->assertJsonPath('summary.deaths', 420)
            ->assertJsonPath('players.0.name', 'P020')->assertJsonPath('players.0.kills', 20)
            ->assertJsonPath('players.0.user_id', $user->id)->assertJsonPath('meta.total', 21)
            ->assertJsonPath('personal.assists', 20)->assertJsonCount(20, 'players')
            ->assertJsonMissingPath('players.0.uuid')->assertJsonMissingPath('players.0.email');
        $this->getJson('/api/minecraft/modes/buildffa?page=2')->assertOk()
            ->assertJsonPath('players.0.place', 21)->assertJsonPath('players.0.assists', null);
        $this->getJson('/api/minecraft/modes/buildffa?metric=best_streak')->assertOk()
            ->assertJsonPath('players.0.name', 'p000')->assertJsonPath('players.0.best_streak', 20);
        $this->getJson('/api/minecraft/modes/buildffa?metric=wins')->assertUnprocessable();
        $this->getJson('/api/minecraft/modes/bedwars?metric=kills')->assertUnprocessable();
    }

    public function test_modern_fastbridge_tracks_archives_and_gemrush_are_published(): void
    {
        $body = $this->snapshot();
        $row = ['uuid' => self::ALICE, 'name' => 'Alice', 'map' => '16x1', 'best' => 1234, 'attempts24' => 3, 'finishes24' => 2];
        $body['fastbridge']['tables']['current'] = [$row];
        $body['fastbridge']['tables']['plates'] = [array_replace($row, ['map' => '24', 'best' => 2400])];
        $body['fastbridge']['tables']['previous'] = [array_replace($row, ['map' => '38x3', 'best' => 3800])];
        $body['gemrush'] = ['configured' => true, 'online' => 2, 'players' => [
            ['uuid' => self::ALICE, 'name' => 'Alice', 'wins' => 3, 'kills' => 4],
            ['uuid' => self::BOB, 'name' => 'Bob', 'wins' => 1, 'kills' => 10],
        ]];
        $this->postJson('/api/minecraft/modes/snapshot', $body, $this->headers)->assertOk();
        $this->getJson('/api/minecraft/modes/fastbridge')->assertOk()
            ->assertJsonPath('distance', '16x1')->assertJsonPath('players.0.best', 1234)
            ->assertJsonFragment(['key' => '16x1', 'label' => '16 блоков · подъём 1', 'records' => 1]);
        $this->getJson('/api/minecraft/modes/fastbridge?table=plates&distance=24')->assertOk()->assertJsonPath('players.0.best', 2400);
        $this->getJson('/api/minecraft/modes/fastbridge?table=previous&distance=38x3')->assertOk()->assertJsonPath('players.0.best', 3800);
        $this->getJson('/api/minecraft/modes/gemrush')->assertOk()
            ->assertJsonPath('summary.wins', 4)->assertJsonPath('summary.kills', 14)
            ->assertJsonPath('summary.online', 2)->assertJsonPath('players.0.name', 'Alice')
            ->assertJsonMissingPath('players.0.uuid')->assertJsonMissingPath('players.0.deaths');
        $this->getJson('/api/minecraft/modes/gemrush?metric=kills')->assertOk()->assertJsonPath('players.0.name', 'Bob');
        $this->getJson('/api/minecraft/modes/gemrush?metric=beds')->assertUnprocessable();
    }

    public function test_private_payload_is_rejected_and_old_capture_cannot_replace_new(): void
    {
        $body = $this->snapshot();
        $this->postJson('/api/minecraft/modes/snapshot', $body, $this->headers)->assertOk();
        $old = $body;
        $old['captured_at'] = now()->subDay()->toIso8601String();
        $old['bedwars']['players'][0]['wins'] = 999;
        $this->postJson('/api/minecraft/modes/snapshot', $old, $this->headers)->assertOk();
        $this->getJson('/api/minecraft/modes/bedwars')->assertJsonPath('players.0.wins', 8);
        $body['fastbridge']['history'][0]['public'] = false;
        $this->postJson('/api/minecraft/modes/snapshot', $body, $this->headers)->assertUnprocessable();
        $this->getJson('/api/minecraft/modes/fastbridge?distance=bad')->assertUnprocessable();
        $this->getJson('/api/minecraft/modes/duels')->assertNotFound();
    }

    public function test_real_native_fixture_matches_endpoint_contract(): void
    {
        $body = json_decode(file_get_contents(base_path('tests/Fixtures/native_modes_snapshot.json')), true, flags: JSON_THROW_ON_ERROR);
        $body['captured_at'] = now()->toIso8601String();
        $this->postJson('/api/minecraft/modes/snapshot', $body, $this->headers)->assertOk();
        $this->getJson('/api/minecraft/modes/fastbridge')->assertOk()->assertJsonPath('players.0.best', 2345);
    }
}
