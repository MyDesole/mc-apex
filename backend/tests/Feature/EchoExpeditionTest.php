<?php

namespace Tests\Feature;

use App\Domains\Players\Services\EchoExpeditionService;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\TestCase;

class EchoExpeditionTest extends TestCase
{
    use RefreshDatabase;

    private string $url = '/api/world/echo/expeditions';

    private function player(): User
    {
        $u = User::factory()->create();
        $this->actingAs($u);
        DB::table('echo_adventures')->insert(['user_id' => $u->id, 'chapter' => 1, 'evidence' => '[]', 'visits' => '[]', 'quests' => '[]', 'activities' => '[]', 'decisions' => '[]', 'ending_history' => '[]', 'created_at' => now(), 'updated_at' => now()]);

        return $u;
    }

    public function test_access_and_order_are_enforced(): void
    {
        $this->getJson($this->url)->assertUnauthorized();
        $u = User::factory()->create();
        $this->actingAs($u);
        $this->postJson($this->url.'/open', ['mission' => 'mill'])->assertUnprocessable();
        $this->player();
        $this->postJson($this->url.'/open', ['mission' => 'archive'])->assertUnprocessable();
        $this->getJson($this->url)->assertOk()->assertJsonPath('missions.0.unlocked', true)->assertJsonPath('missions.1.unlocked', false);
    }

    public function test_server_movement_persists_and_retries_do_not_move_twice(): void
    {
        $u = $this->player();
        $this->postJson($this->url.'/open', ['mission' => 'mill'])->assertOk()->assertJsonPath('state.player', [2, 6]);
        $body = ['mission' => 'mill', 'revision' => 0, 'request_id' => (string) Str::uuid(), 'commands' => ['right']];
        $this->postJson($this->url.'/command', $body)->assertOk()->assertJsonPath('state.player', [3, 6])->assertJsonPath('revision', 1);
        $this->postJson($this->url.'/command', $body)->assertOk()->assertJsonPath('state.player', [3, 6])->assertJsonPath('revision', 1);
        $body['request_id'] = (string) Str::uuid();
        $this->postJson($this->url.'/command', $body)->assertConflict();
        $this->postJson($this->url.'/open', ['mission' => 'mill'])->assertOk()->assertJsonPath('state.player', [3, 6]);
        $this->actingAs(User::factory()->create());
        $this->postJson($this->url.'/command', $body)->assertUnprocessable();
        $this->actingAs($u);
        $body['revision'] = 1;
        $body['commands'] = ['teleport'];
        $this->postJson($this->url.'/command', $body)->assertUnprocessable();
    }

    private function step(EchoExpeditionService $engine, array $m, array &$s, string $command): void
    {
        [$s] = $engine->simulate($m, $s, [$command]);
    }

    private function walk(EchoExpeditionService $engine, array $m, array &$s, int $x, int $y): void
    {
        $tries = 0;
        while ($s['player'] !== [$x, $y] && $tries++ < 40) {
            $dx = $x - $s['player'][0];
            $dy = $y - $s['player'][1];
            $this->step($engine, $m, $s, $dx > 0 ? 'right' : ($dx < 0 ? 'left' : ($dy > 0 ? 'down' : 'up')));
        }
        $this->assertSame([$x, $y], $s['player'], json_encode($s));
    }

    public function test_all_three_routes_can_be_completed_using_the_real_rules(): void
    {
        $u = $this->player();
        $engine = app(EchoExpeditionService::class);
        foreach (array_intersect_key($engine->maps(), array_flip(['mill', 'archive', 'prison'])) as $key => $m) {
            $opened = $engine->open($u, $key);
            $s = $opened['state'];
            if ($m['plate']) {
                $this->walk($engine, $m, $s, 3, 6);
                $this->walk($engine, $m, $s, 5, 6);
                $this->assertSame([6, 6], $s['crate']);
                $this->walk($engine, $m, $s, 5, 7);
                $this->walk($engine, $m, $s, 7, 7);
                $this->walk($engine, $m, $s, 7, 6);
            } else {
                $this->walk($engine, $m, $s, 7, 6);
            }
            if ($m['mirror']) {
                $this->walk($engine, $m, $s, 7, 2);
                $this->step($engine, $m, $s, 'interact');
                $this->assertContains([6, 4], $engine->beam($m, $s));
                $this->walk($engine, $m, $s, 7, 7);
            } else {
                $this->walk($engine, $m, $s, 7, 7);
            }
            $this->assertTrue($s['gate']);
            $this->walk($engine, $m, $s, 4, 7);
            $this->step($engine, $m, $s, 'shift');
            $this->walk($engine, $m, $s, 4, 9);
            $this->walk($engine, $m, $s, 3, 9);
            $this->walk($engine, $m, $s, 3, 10);
            $this->assertTrue($s['key']);
            $this->walk($engine, $m, $s, 4, 10);
            $this->walk($engine, $m, $s, 4, 7);
            $this->step($engine, $m, $s, 'shift');
            $this->walk($engine, $m, $s, 7, 7);
            $this->walk($engine, $m, $s, 7, 6);
            $this->walk($engine, $m, $s, 9, 6);
            $this->step($engine, $m, $s, 'pulse');
            $this->walk($engine, $m, $s, 11, 6);
            $this->step($engine, $m, $s, 'interact');
            $this->assertTrue($s['door']);
            $this->walk($engine, $m, $s, 16, 6);
            $this->walk($engine, $m, $s, 16, 3);
            $this->assertTrue($s['fragment']);
            $this->walk($engine, $m, $s, 17, 3);
            $this->walk($engine, $m, $s, 17, 10);
            $this->walk($engine, $m, $s, 16, 10);
            $this->assertTrue($s['completed']);
            // Finish through the public command path, not a client-supplied completion flag.
            $s['completed'] = false;
            $s['player'] = [16, 9];
            DB::table('echo_expeditions')->where('user_id', $u->id)->where('mission', $key)->update(['state' => json_encode($s)]);
            $done = $engine->command($u, $key, 0, (string) Str::uuid(), ['down']);
            $this->assertTrue($done['state']['completed']);
            $this->assertNotNull(DB::table('echo_expeditions')->where('user_id', $u->id)->where('mission', $key)->value('completed_at'));
        }
    }

    public function test_memory_bridge_door_crates_and_pulse_have_real_constraints(): void
    {
        $u = $this->player();
        $engine = app(EchoExpeditionService::class);
        $opened = $engine->open($u, 'mill');
        $m = $opened['mission'];
        $s = $opened['state'];
        $s['player'] = [4, 7];
        $this->step($engine, $m, $s, 'down');
        $this->assertSame([4, 7], $s['player']);
        $this->step($engine, $m, $s, 'shift');
        $this->step($engine, $m, $s, 'down');
        $this->assertSame([4, 8], $s['player']);
        $this->step($engine, $m, $s, 'shift');
        $this->assertSame('memory', $s['phase']);
        $s['player'] = [3, 6];
        $this->step($engine, $m, $s, 'right');
        $this->assertSame([3, 6], $s['player']);
        $this->assertSame([4, 6], $s['crate']);
        $s['player'] = [11, 6];
        $this->step($engine, $m, $s, 'interact');
        $this->assertFalse($s['door']);
        $this->step($engine, $m, $s, 'right');
        $this->assertSame([11, 6], $s['player']);
        $this->step($engine, $m, $s, 'pulse');
        $turn = $s['turn'];
        $this->step($engine, $m, $s, 'pulse');
        $this->assertSame($turn, $s['turn']);
    }

    public function test_patrol_detection_and_pulse_freeze_preserve_findings(): void
    {
        $u = $this->player();
        $engine = app(EchoExpeditionService::class);
        $s = $engine->open($u, 'mill')['state'];
        $m = $engine->maps()['archive'];
        $s['player'] = [4, 5];
        $s['turn'] = 0;
        $s['fragment'] = true;
        $this->step($engine, $m, $s, 'wait');
        $this->assertSame($m['spawn'], $s['player']);
        $this->assertSame(2, $s['hearts']);
        $this->assertTrue($s['fragment']);
        $s['player'] = [4, 5];
        $s['turn'] = 0;
        $s['pulse_at'] = -6;
        $this->step($engine, $m, $s, 'pulse');
        $this->assertSame([4, 5], $s['player']);
        $this->assertSame(2, $s['hearts']);
    }

    public function test_large_routes_require_previous_locations_and_the_story_chapter(): void
    {
        $u = $this->player();
        foreach (['mill', 'archive', 'prison'] as $key) {
            DB::table('echo_expeditions')->insert(['user_id' => $u->id, 'mission' => $key, 'state' => '{}', 'completed_at' => now(), 'created_at' => now(), 'updated_at' => now()]);
        }
        $this->postJson($this->url.'/open', ['mission' => 'ruins_01'])->assertUnprocessable();
        DB::table('echo_adventures')->where('user_id', $u->id)->update(['chapter' => 3]);
        $data = $this->postJson($this->url.'/open', ['mission' => 'ruins_01'])->assertOk()->json();
        $this->assertCount(19, $data['mission']['map']);
        $this->postJson($this->url.'/command', ['mission' => 'ruins_01', 'revision' => 0, 'request_id' => (string) Str::uuid(), 'commands' => ['anchor']])->assertOk()->assertJsonPath('state.anchor', [2, 9]);
        $this->postJson($this->url.'/open', ['mission' => 'ruins_02'])->assertUnprocessable();
    }
}
