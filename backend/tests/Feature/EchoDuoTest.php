<?php

namespace Tests\Feature;

use App\Domains\Players\Services\EchoDuoEngine;
use App\Domains\Players\Services\EchoExpeditionService;
use App\Domains\Players\Services\EchoVillageState;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\TestCase;

class EchoDuoTest extends TestCase
{
    use RefreshDatabase;

    private function map(): array
    {
        return app(EchoExpeditionService::class)->maps()['duo_lantern'];
    }

    private function step(array &$s, string $cmd): void
    {
        [$s] = app(EchoExpeditionService::class)->simulate($this->map(), $s, [$cmd]);
    }

    private function walk(array &$s, array $target): void
    {
        $m = $this->map();
        $blocked = app(EchoDuoEngine::class)->present($m, $s)['blocked'];
        $queue = [[$s[$s['active']], []]];
        $seen = [];
        $found = null;
        for ($i = 0; $i < count($queue); $i++) {
            [$p,$path] = $queue[$i];
            if ($p === $target) {
                $found = $path;
                break;
            }
            foreach (['up' => [0, -1], 'right' => [1, 0], 'down' => [0, 1], 'left' => [-1, 0]] as $cmd => [$dx,$dy]) {
                $q = [$p[0] + $dx, $p[1] + $dy];
                $k = implode(',', $q);
                if (isset($seen[$k]) || $q[0] < 0 || $q[1] < 0 || ! isset($m['map'][$q[1]][$q[0]]) || in_array($q, $blocked, true)) {
                    continue;
                }
                $seen[$k] = true;
                $queue[] = [$q, [...$path, $cmd]];
            }
        }
        $this->assertNotNull($found, 'No real route to '.implode(',', $target));
        foreach ($found as $cmd) {
            $this->step($s, $cmd);
        }
        $this->assertSame($target, $s[$s['active']], $s['message']);
    }

    public function test_full_joint_route_is_solvable_without_teleports_and_requires_both_returning(): void
    {
        $m = $this->map();
        $s = app(EchoDuoEngine::class)->initial($m);
        $this->step($s, 'switch');
        $this->walk($s, [10, 2]);
        $this->walk($s, [10, 4]);
        $this->step($s, 'switch');
        $this->walk($s, [5, 9]);
        $this->step($s, 'interact');
        $this->assertSame(['west'], $s['gates']);
        $this->walk($s, [12, 9]);
        $this->step($s, 'switch');
        $this->walk($s, [19, 2]);
        $this->walk($s, [18, 4]);
        $this->step($s, 'switch');
        $this->walk($s, [13, 9]);
        $this->step($s, 'interact');
        $this->assertSame(['west', 'east'], $s['gates']);
        $this->walk($s, [19, 9]);
        $this->step($s, 'interact');
        $this->assertFalse($s['lamp']);
        $this->step($s, 'switch');
        $this->walk($s, [20, 8]);
        $this->step($s, 'switch');
        $this->step($s, 'interact');
        $this->assertTrue($s['lamp']);
        $this->walk($s, [19, 10]);
        $this->walk($s, [20, 10]);
        $this->assertFalse($s['completed']);
        $this->step($s, 'switch');
        $this->walk($s, [20, 9]);
        $this->assertTrue($s['completed']);
        $this->assertSame([0, 1], $s['notes']);
        $old = $s;
        $this->step($s, 'rescue');
        $this->assertSame($old, $s);
        $this->step($s, 'explore');
        $this->assertFalse($s['completed']);
        $this->assertTrue($s['lamp']);
        $this->assertSame([0, 1], $s['notes']);
    }

    public function test_actor_specific_passages_and_mechanisms_are_server_enforced(): void
    {
        $s = app(EchoDuoEngine::class)->initial($this->map());
        $this->walk($s, [6, 3]);
        $turn = $s['turn'];
        $this->step($s, 'right');
        $this->assertSame([6, 3], $s['player']);
        $this->assertSame($turn, $s['turn']);
        $this->walk($s, [5, 9]);
        $this->step($s, 'interact');
        $this->assertSame([], $s['gates']);
        $this->step($s, 'switch');
        $this->walk($s, [10, 4]);
        $this->step($s, 'interact');
        $this->assertSame([], $s['gates']);
        $this->step($s, 'switch');
        $this->step($s, 'interact');
        $this->step($s, 'switch');
        $this->walk($s, [14, 3]);
        $this->step($s, 'right');
        $this->assertSame([14, 3], $s['echo']);
        $this->step($s, 'rescue');
        $this->assertSame(['west'], $s['gates']);
        $this->assertSame([2, 9], $s['player']);
        $this->assertSame([3, 9], $s['echo']);
    }

    private function user(): User
    {
        $u = User::factory()->create();
        $this->actingAs($u);
        DB::table('echo_adventures')->insert(['user_id' => $u->id, 'chapter' => 3, 'evidence' => '[]', 'visits' => '[]', 'quests' => '[]', 'activities' => '[]', 'decisions' => '[]', 'ending_history' => '[]', 'created_at' => now(), 'updated_at' => now()]);

        return $u;
    }

    public function test_save_retry_revision_unlock_and_ending_rules(): void
    {
        $u = $this->user();
        $url = '/api/world/echo/expeditions';
        $this->postJson($url.'/open', ['mission' => 'duo_lantern'])->assertUnprocessable();
        DB::table('echo_expeditions')->insert(['user_id' => $u->id, 'mission' => 'mill', 'state' => '{}', 'revision' => 0, 'completed_at' => now(), 'created_at' => now(), 'updated_at' => now()]);
        $this->postJson($url.'/open', ['mission' => 'duo_lantern'])->assertOk()->assertJsonPath('state.active', 'player');
        $body = ['mission' => 'duo_lantern', 'revision' => 0, 'request_id' => (string) Str::uuid(), 'commands' => ['switch']];
        $this->postJson($url.'/command', $body)->assertOk()->assertJsonPath('state.active', 'echo')->assertJsonPath('revision', 1);
        $this->postJson($url.'/command', $body)->assertOk()->assertJsonPath('state.active', 'echo')->assertJsonPath('revision', 1);
        $this->postJson($url.'/open', ['mission' => 'duo_lantern'])->assertOk()->assertJsonPath('state.echo', [3, 9]);
        $body['request_id'] = (string) Str::uuid();
        $this->postJson($url.'/command', $body)->assertConflict();
        foreach (['departure', 'silence', 'keeper'] as $ending) {
            DB::table('echo_adventures')->where('user_id', $u->id)->update(['ending' => $ending]);
            $this->postJson($url.'/open', ['mission' => 'duo_lantern'])->assertUnprocessable();
            $body['revision'] = 1;
            $this->postJson($url.'/command', $body)->assertUnprocessable();
        }
        $this->actingAs(User::factory()->create());
        $this->postJson($url.'/command', $body)->assertUnprocessable();
    }

    public function test_village_beacon_requires_a_completed_return_not_a_partial_save(): void
    {
        $u = $this->user();
        DB::table('echo_adventures')->where('user_id', $u->id)->update(['chapter' => 8]);
        $state = app(EchoDuoEngine::class)->initial($this->map());
        $state['lamp'] = true;
        DB::table('echo_expeditions')->insert(['user_id' => $u->id, 'mission' => 'duo_lantern', 'state' => json_encode($state), 'revision' => 0, 'created_at' => now(), 'updated_at' => now()]);
        $before = $this->getJson('/api/world/echo/season')->assertOk()->json('village');
        $this->assertFalse(collect($before)->firstWhere('key', 'lantern')['ready']);
        DB::table('echo_expeditions')->where('user_id', $u->id)->update(['completed_at' => now()]);
        $after = $this->getJson('/api/world/echo/season')->assertOk()->json('village');
        $this->assertTrue(collect($after)->firstWhere('key', 'lantern')['ready']);
    }

    public function test_village_does_not_claim_unfinished_work_or_erase_silence_consequences(): void
    {
        $v = app(EchoVillageState::class);
        $this->assertSame([], $v->build([], null, false, null));
        $quests = [['key' => 'tessa', 'unlocked' => true, 'done' => false], ['key' => 'naya', 'unlocked' => true, 'done' => true], ['key' => 'ivar', 'unlocked' => false, 'done' => false]];
        $places = $v->build($quests, null, false, 'disabled');
        $this->assertCount(3, $places);
        $this->assertSame([false, false, false],array_column($places,'ready'));
        $quests[0]['done'] = true;
        $places = $v->build($quests,'silence',true,'restored');
        $this->assertSame([true, true, true],array_column($places,'ready'));
        $this->assertStringContainsString('больше не помнит',$places[0]['text']);
    }
}
