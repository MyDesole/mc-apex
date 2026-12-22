<?php

namespace Tests\Feature;

use App\Domains\Users\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\TestCase;

class WinterClimbTest extends TestCase
{
    use RefreshDatabase;

    protected function setUp(): void
    {
        parent::setUp();
        config(['winter.enabled' => true, 'winter.node' => getenv('WINTER_NODE') ?: '/usr/bin/node']);
        CarbonImmutable::setTestNow('2026-12-10 12:00:00+03:00');
    }

    protected function tearDown(): void
    {
        CarbonImmutable::setTestNow();
        parent::tearDown();
    }

    public function test_guest_can_see_real_empty_leaderboard_but_cannot_submit(): void
    {
        $this->getJson('/api/winter')->assertOk()->assertJsonPath('leaders', [])->assertJsonPath('participants', 0);
        $this->postJson('/api/winter/start')->assertUnauthorized();
        $this->postJson('/api/winter/sync')->assertUnauthorized();
        config(['winter.enabled' => false]);
        $this->getJson('/api/winter')->assertNotFound();
    }

    public function test_server_replays_inputs_and_does_not_accept_forged_heights(): void
    {
        $this->actingAs(User::factory()->create());
        $run = $this->postJson('/api/winter/start')->assertOk()->json('run_id');
        $chunk = ['run_id' => $run, 'sequence' => 1, 'inputs' => [[4, 1], [0, 119]], 'height' => 999999, 'snowflakes' => 999999];
        $result = $this->postJson('/api/winter/sync', $chunk)->assertOk();
        $this->assertLessThan(200, $result->json('state.best'));
        $this->assertGreaterThan(0, $result->json('state.best'));
        $this->assertSame(0, $result->json('state.flakes'));
        $row = DB::table('winter_climbers')->first();
        $this->assertSame((int) floor($result->json('state.best') * 0.25), $row->best_height);
        $this->postJson('/api/winter/sync', $chunk)->assertOk()->assertExactJson($result->json());
        $this->postJson('/api/winter/sync', [...$chunk, 'sequence' => 3])->assertConflict();
        $this->postJson('/api/winter/sync', [...$chunk, 'sequence' => 2, 'inputs' => [[0, 241]]])->assertUnprocessable();
        $this->postJson('/api/winter/sync', [...$chunk, 'sequence' => 2, 'inputs' => [[0, 240]]])->assertUnprocessable();
    }

    public function test_gifts_are_idempotent_and_an_old_tab_cannot_overwrite_a_new_run(): void
    {
        $user = User::factory()->create();
        $this->actingAs($user);
        $run = $this->postJson('/api/winter/start')->assertOk()->json('run_id');
        $state = json_decode(DB::table('winter_climbers')->value('state'), true);
        $state['gifts'] = [['id' => 'fixture', 'x' => 190, 'y' => 0, 'born' => -100, 'value' => 10, 'buff' => 'doubleJump']];
        DB::table('winter_climbers')->update(['state' => json_encode($state)]);
        $chunk = ['run_id' => $run, 'sequence' => 1, 'inputs' => [[0, 1]]];
        $this->postJson('/api/winter/sync', $chunk)->assertOk()->assertJsonPath('state.flakes', 10)->assertJsonPath('state.buffs.doubleJump', 3601);
        $this->postJson('/api/winter/sync', $chunk)->assertOk()->assertJsonPath('state.flakes', 10)->assertJsonPath('state.buffs.doubleJump', 3601);
        $this->assertSame(10, DB::table('winter_climbers')->value('snowflakes'));
        $this->postJson('/api/winter/start')->assertOk();
        $this->postJson('/api/winter/sync', [...$chunk, 'sequence' => 2])->assertConflict();
    }

    public function test_ranking_ties_and_deadline_keep_results_frozen(): void
    {
        $users = User::factory()->count(3)->create();
        foreach ($users as $index => $user) {
            $this->actingAs($user)->postJson('/api/winter/start')->assertOk();
            DB::table('winter_climbers')->where('user_id', $user->id)->update(['best_height' => 100, 'best_at' => now()->addSeconds($index)]);
        }
        $users[2]->update(['is_banned' => true]);
        $this->actingAs($users[1])->getJson('/api/winter')->assertOk()
            ->assertJsonPath('participants', 2)->assertJsonPath('me.rank', 2)->assertJsonPath('leaders.0.user_id', $users[0]->id);
        $run = $this->postJson('/api/winter/start')->assertOk()->json('run_id');
        CarbonImmutable::setTestNow('2027-01-08 00:00:00+03:00');
        $this->postJson('/api/winter/start')->assertConflict();
        $this->postJson('/api/winter/sync', ['run_id' => $run, 'sequence' => 1, 'inputs' => [[0, 1]]])->assertConflict();
        $this->getJson('/api/winter')->assertOk()->assertJsonPath('open', false)->assertJsonPath('leaders.0.height', 100);
    }

    public function test_game_over_is_persistent_until_an_explicit_free_new_run(): void
    {
        $user = User::factory()->create();
        $this->actingAs($user);
        $run = $this->postJson('/api/winter/start')->assertOk()->json('run_id');
        $chunk = ['run_id' => $run, 'sequence' => 1, 'inputs' => [[8, 1], [0, 1], [8, 1], [0, 1], [8, 1], [0, 1], [8, 1], [0, 1], [8, 1]]];
        $result = $this->postJson('/api/winter/sync', $chunk)->assertOk()->assertJsonPath('state.lives', 0);
        $this->postJson('/api/winter/sync', $chunk)->assertOk()->assertExactJson($result->json());
        $this->getJson('/api/winter')->assertOk()->assertJsonPath('me.lives', 0);
        $this->postJson('/api/winter/start')->assertOk()->assertJsonPath('state.lives', 5)->assertJsonPath('state.y', 0)->assertJsonPath('state.checkpoint', 0);
    }

    private function exhaustLives(): void
    {
        $row = DB::table('winter_climbers')->first();
        $state = json_decode($row->state, true);
        $state['lives'] = 0;
        DB::table('winter_climbers')->where('id', $row->id)->update(['state' => json_encode($state)]);
    }

    public function test_life_purchases_charge_the_quoted_ladder_once_and_revoke_old_runs(): void
    {
        $user = User::factory()->create(['apex_coins' => 2000000]);
        $this->actingAs($user);
        $run = $this->postJson('/api/winter/start')->assertOk()->json('run_id');
        $first = ['purchase_id' => (string) Str::uuid(), 'expected_price' => 10000];
        $this->postJson('/api/winter/life', $first)->assertConflict();
        $this->assertSame(2000000, (int) $user->fresh()->apex_coins);
        $this->exhaustLives();
        $this->postJson('/api/winter/life', $first)->assertOk()->assertJsonPath('balance', 1990000)->assertJsonPath('life_price', 20000)->assertJsonPath('state.lives', 1);
        $this->postJson('/api/winter/life', $first)->assertOk()->assertJsonPath('purchased', false)->assertJsonPath('balance', 1990000);
        $this->postJson('/api/winter/sync', ['run_id' => $run, 'sequence' => 1, 'inputs' => [[0, 1]]])->assertConflict();
        $this->assertDatabaseCount('coin_transactions', 1);
        foreach ([20000, 50000, 100000, 200000, 500000] as $price) {
            $this->exhaustLives();
            $this->postJson('/api/winter/life', ['purchase_id' => (string) Str::uuid(), 'expected_price' => $price])->assertOk();
        }
        $this->assertSame(1120000, (int) $user->fresh()->apex_coins);
        $this->getJson('/api/winter')->assertOk()->assertJsonPath('me.life_price', 1000000)->assertJsonPath('me.life_purchases', 6);
        $this->assertDatabaseCount('coin_transactions', 6);
        $this->postJson('/api/winter/start')->assertOk()->assertJsonPath('state.lives', 5)->assertJsonPath('life_price', 10000);
        $this->assertSame(0, DB::table('winter_climbers')->value('life_purchases'));
        $this->assertSame(1120000, (int) $user->fresh()->apex_coins);
    }

    public function test_insufficient_funds_stale_quotes_and_closed_event_never_charge(): void
    {
        $user = User::factory()->create(['apex_coins' => 9999]);
        $this->actingAs($user)->postJson('/api/winter/start')->assertOk();
        $this->exhaustLives();
        $quote = ['purchase_id' => (string) Str::uuid(), 'expected_price' => 10000];
        $this->postJson('/api/winter/life', [...$quote, 'expected_price' => 1])->assertConflict();
        $this->postJson('/api/winter/life', $quote)->assertUnprocessable();
        CarbonImmutable::setTestNow('2027-01-08 00:00:00+03:00');
        $this->postJson('/api/winter/life', $quote)->assertConflict();
        $this->assertSame(9999, (int) $user->fresh()->apex_coins);
        $this->assertDatabaseCount('coin_transactions', 0);
        $this->assertSame(0, DB::table('winter_climbers')->value('life_purchases'));
    }

    public function test_new_runs_keep_best_score_and_loot_but_restart_climbing_from_zero(): void
    {
        $user = User::factory()->create(['apex_coins' => 50000]);
        $this->actingAs($user)->postJson('/api/winter/start')->assertOk();
        DB::table('winter_climbers')->update(['best_height' => 6283, 'best_at' => now(), 'snowflakes' => 221, 'gifts' => 20, 'life_purchases' => 3]);
        $this->postJson('/api/winter/start')->assertOk()->assertJsonPath('state.y', 0)->assertJsonPath('state.tick', 0)
            ->assertJsonPath('state.best', 0)->assertJsonPath('state.lives', 5)->assertJsonPath('state.flakes', 221)->assertJsonPath('state.collected', 20)->assertJsonPath('life_price', 10000);
        $this->getJson('/api/winter')->assertOk()->assertJsonPath('me.height', 6283)->assertJsonPath('me.life_purchases', 0);
        $this->assertSame(50000, (int) $user->fresh()->apex_coins);
        $this->assertDatabaseCount('coin_transactions', 0);
    }

    public function test_sparse_ledge_saves_are_repaired_and_empty_maps_stay_objects(): void
    {
        $this->actingAs(User::factory()->create());
        $run = $this->postJson('/api/winter/start')->assertOk()->json('run_id');
        $row = DB::table('winter_climbers')->first();
        $state = json_decode($row->state, true);
        $state['fragile'] = array_fill(0, 346, null);
        $state['fragile'][345] = ['since' => 100, 'until' => 496];
        DB::table('winter_climbers')->update(['state' => json_encode($state)]);
        $this->postJson('/api/winter/sync', ['run_id' => $run, 'sequence' => 1, 'inputs' => [[0, 1]]])->assertOk()->assertJsonPath('state.tick', 1);
        $saved = json_decode(DB::table('winter_climbers')->value('state'));
        $this->assertIsObject($saved->fragile);
        $this->assertSame(['345'], array_map('strval', array_keys(get_object_vars($saved->fragile))));
        $this->postJson('/api/winter/start')->assertOk();
        $saved = json_decode(DB::table('winter_climbers')->value('state'));
        $this->assertIsObject($saved->fragile);
        $this->assertSame([], get_object_vars($saved->fragile));
    }

    public function test_permanent_upgrades_spend_snowflakes_once_and_apply_on_the_next_run(): void
    {
        $user = User::factory()->create(['apex_coins' => 100000]);
        $this->actingAs($user);
        $oldRun = $this->postJson('/api/winter/start')->assertOk()->json('run_id');
        $state = json_decode(DB::table('winter_climbers')->value('state'), true);
        $state['flakes'] = 3000;
        DB::table('winter_climbers')->update(['snowflakes' => 3000, 'state' => json_encode($state)]);
        $order = ['purchase_id' => (string) Str::uuid(), 'upgrade' => 'air_jump', 'expected_level' => 0];
        $this->postJson('/api/winter/upgrades', $order)->assertOk()->assertJsonPath('snowflakes', 2400)->assertJsonPath('upgrades.air_jump', 1);
        $this->postJson('/api/winter/upgrades', $order)->assertOk()->assertJsonPath('purchased', false)->assertJsonPath('snowflakes', 2400);
        $this->postJson('/api/winter/sync', ['run_id' => $oldRun, 'sequence' => 1, 'inputs' => [[0, 1]]])->assertOk()->assertJsonPath('state.flakes', 2400)->assertJsonPath('state.extraJumps', 0);
        $this->postJson('/api/winter/start')->assertOk()->assertJsonPath('state.extraJumps', 3)->assertJsonPath('state.upgrades.air_jump', 1);
        $this->postJson('/api/winter/start')->assertOk()->assertJsonPath('state.extraJumps', 3)->assertJsonPath('state.upgrades.air_jump', 1);
        $this->assertSame(100000, (int) $user->fresh()->apex_coins);
        $this->assertDatabaseCount('coin_transactions', 0);
        $this->assertDatabaseCount('winter_upgrade_orders', 1);
        $this->postJson('/api/winter/upgrades', [...$order, 'purchase_id' => (string) Str::uuid()])->assertConflict();
    }

    public function test_upgrade_limits_and_insufficient_snowflakes_do_not_change_currency(): void
    {
        $this->actingAs(User::factory()->create())->postJson('/api/winter/start')->assertOk();
        $data = ['purchase_id' => (string) Str::uuid(), 'upgrade' => 'reserve_life', 'expected_level' => 0];
        $this->postJson('/api/winter/upgrades', $data)->assertUnprocessable();
        DB::table('winter_climbers')->update(['snowflakes' => 5000]);
        $this->postJson('/api/winter/upgrades', $data)->assertOk();
        $this->postJson('/api/winter/upgrades', [...$data, 'purchase_id' => (string) Str::uuid(), 'expected_level' => 1])->assertOk()->assertJsonPath('snowflakes', 1250);
        $this->postJson('/api/winter/upgrades', [...$data, 'purchase_id' => (string) Str::uuid(), 'expected_level' => 2])->assertUnprocessable();
        $this->postJson('/api/winter/start')->assertOk()->assertJsonPath('state.reserves', 2)->assertJsonPath('state.lives', 5);
        $this->getJson('/api/winter')->assertOk()->assertJsonPath('me.snowflakes', 1250)->assertJsonPath('me.upgrades.reserve_life', 2);
    }
}
