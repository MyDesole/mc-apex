<?php

namespace Tests\Feature;

use App\Domains\Players\Services\EchoQuarterService;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\TestCase;

class EchoQuarterTest extends TestCase
{
    use RefreshDatabase;

    private string $url = '/api/world/echo/quarter';

    private int $revision = 0;

    private function player(int $chapter = 5, array $evidence = ['letters', 'addresses']): User
    {
        $u = User::factory()->create(['apex_coins' => 12345]);
        $this->actingAs($u);
        DB::table('echo_adventures')->insert(['user_id' => $u->id, 'chapter' => $chapter, 'evidence' => json_encode($evidence), 'visits' => '[]', 'quests' => '[]', 'activities' => '{"main:cell":{"answers":["existing"]}}', 'decisions' => '{"2":"invite"}', 'ending_history' => '[]', 'created_at' => now(), 'updated_at' => now()]);

        return $u;
    }

    private function action(string $action, array $extra = []): array
    {
        $data = $this->postJson($this->url.'/act', ['action' => $action, 'revision' => $this->revision, 'request_id' => (string) Str::uuid()] + $extra)->assertOk()->json();
        $this->revision = $data['revision'];

        return $data;
    }

    private function solve(): void
    {
        $this->action('visit', ['place' => 'pump']);
        foreach ([0 => 1, 1 => 1, 2 => 2, 3 => 3] as $cell => $turns) {
            for ($i = 0; $i < $turns; $i++) {
                $this->action('turn', ['cell' => $cell]);
            }
        }
        $this->action('pump');
    }

    public function test_discovery_is_private_and_requires_the_story_evidence_not_only_a_url(): void
    {
        $this->getJson($this->url)->assertUnauthorized();
        $u = $this->player(4);
        $this->getJson($this->url)->assertForbidden();
        $this->getJson('/api/world/echo/season')->assertOk()->assertJsonPath('secret_location', ['unlocked' => false]);
        DB::table('echo_adventures')->where('user_id', $u->id)->update(['chapter' => 5, 'evidence' => '["letters"]']);
        $this->getJson($this->url)->assertForbidden();
        $this->postJson($this->url.'/act', ['action' => 'visit', 'place' => 'dock', 'revision' => 0, 'request_id' => (string) Str::uuid()])->assertForbidden();
        DB::table('echo_adventures')->where('user_id', $u->id)->update(['evidence' => '["letters","addresses"]']);
        $this->getJson($this->url)->assertOk()->assertJsonPath('drained', false)->assertJsonPath('places.3.locked', true);
        $this->getJson('/api/world/echo/season')->assertOk()->assertJsonPath('secret_location.unlocked', true);
    }

    public function test_water_follows_real_ports_without_jumping_to_adjacent_unconnected_sections(): void
    {
        $e = app(EchoQuarterService::class);
        $this->assertFalse($e->water(array_fill(0, 9, 0))['reaches_exit']);
        $pipes = [1, 1, 2, 3, 0, 0, 0, 0, 0];
        $flow = $e->water($pipes);
        $this->assertTrue($flow['reaches_exit']);
        $this->assertEqualsCanonicalizing([3, 0, 1, 2, 5], $flow['cells']);
        $pipes[1] = 0;
        $flow = $e->water($pipes);
        $this->assertFalse($flow['reaches_exit']);
        $this->assertNotContains(5, $flow['cells']);
    }

    public function test_full_quarter_exploration_has_two_persistent_outcomes_without_economy_or_main_story_changes(): void
    {
        $u = $this->player();
        $this->action('visit', ['place' => 'dock']);
        $this->action('visit', ['place' => 'post']);
        $bad = ['revision' => $this->revision, 'request_id' => (string) Str::uuid()];
        $this->postJson($this->url.'/act', $bad + ['action' => 'visit', 'place' => 'garden'])->assertUnprocessable();
        $this->postJson($this->url.'/act', $bad + ['action' => 'choose', 'choice' => 'beacon'])->assertUnprocessable();
        $this->solve();
        $this->action('visit', ['place' => 'garden']);
        $s = $this->action('visit', ['place' => 'bell']);
        $this->assertTrue($s['can_decide']);
        $s = $this->action('choose', ['choice' => 'beacon']);
        $this->assertSame('beacon', $s['choice']);
        $this->getJson($this->url)->assertOk()->assertJsonPath('outcome.title', 'Огонь для возвращающихся');
        $this->getJson('/api/world/echo/season')->assertOk()->assertJsonPath('secret_location.completed', true);
        $this->postJson($this->url.'/act', ['action' => 'choose', 'choice' => 'shelter', 'revision' => $this->revision, 'request_id' => (string) Str::uuid()])->assertUnprocessable();
        $row = DB::table('echo_adventures')->where('user_id', $u->id)->first();
        $this->assertSame(5, (int) $row->chapter);
        $this->assertSame(['2' => 'invite'], json_decode($row->decisions, true));
        $this->assertSame(['answers' => ['existing']], json_decode($row->activities, true)['main:cell']);
        $this->assertSame(12345, $u->fresh()->apex_coins);
        // A different player can select the other outcome; neither changes anyone else's map.
        $other = $this->player();
        $this->revision = 0;
        $this->action('visit', ['place' => 'dock']);
        $this->action('visit', ['place' => 'post']);
        $this->solve();
        $this->action('visit', ['place' => 'garden']);
        $this->action('visit', ['place' => 'bell']);
        $this->assertSame('shelter', $this->action('choose', ['choice' => 'shelter'])['choice']);
        $this->actingAs($u);
        $this->getJson($this->url)->assertOk()->assertJsonPath('choice', 'beacon');
    }

    public function test_retry_cannot_rotate_twice_and_stale_tab_cannot_overwrite_the_map(): void
    {
        $this->player();
        $this->action('visit', ['place' => 'pump']);
        $body = ['action' => 'turn', 'cell' => 0, 'revision' => $this->revision, 'request_id' => (string) Str::uuid()];
        $this->postJson($this->url.'/act', $body)->assertOk()->assertJsonPath('pipes.0', 1);
        $this->postJson($this->url.'/act', $body)->assertOk()->assertJsonPath('pipes.0', 1);
        $body['request_id'] = (string) Str::uuid();
        $this->postJson($this->url.'/act', $body)->assertConflict();
        $this->postJson($this->url.'/act', array_merge($body, ['revision' => 2, 'cell' => 99]))->assertUnprocessable();
    }

    public function test_silence_keeps_an_already_discovered_physical_location_but_does_not_grant_new_discoveries(): void
    {
        $u = $this->player();
        $this->action('visit', ['place' => 'dock']);
        DB::table('echo_adventures')->where('user_id', $u->id)->update(['ending' => 'silence', 'completed_at' => now()]);
        $this->getJson($this->url)->assertOk();
        $v = $this->player();
        DB::table('echo_adventures')->where('user_id',$v->id)->update(['ending' => 'silence', 'completed_at' => now()]);
        $this->getJson($this->url)->assertForbidden();
    }
}
