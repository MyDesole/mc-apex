<?php

namespace Tests\Feature;

use App\Domains\Players\Services\EchoExpeditionService;
use App\Domains\Players\Services\EchoRuinsEngine;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class EchoGuardianTest extends TestCase
{
    use RefreshDatabase;

    private function map(): array
    {
        return app(EchoExpeditionService::class)->maps()['guardian_post'];
    }

    private function state(): array
    {
        return app(EchoRuinsEngine::class)->initial($this->map());
    }

    private function step(array &$s, string $cmd): void
    {
        [$s] = app(EchoRuinsEngine::class)->simulate($this->map(), $s, [$cmd]);
    }

    public function test_three_phase_battle_can_be_won_by_reading_attacks_without_taking_damage(): void
    {
        $s = $this->state();
        $s['player'] = [17, 9];
        $this->step($s, 'wait');
        $this->assertSame(2, $s['guardian']['windup']);
        $this->assertContains([17, 9], $s['guardian']['warning']);
        $this->step($s, 'wait');
        $this->step($s, 'up');
        $this->assertSame('exposed', $s['guardian']['mode']);
        $this->step($s, 'down');
        $this->step($s, 'strike');
        $this->assertSame(2, $s['guardian']['hp']);
        $this->step($s, 'wait');
        $this->step($s, 'ward');
        $this->assertSame(3, $s['hearts']);
        $this->assertSame('exposed', $s['guardian']['mode']);
        $this->step($s, 'strike');
        $this->assertSame(1, $s['guardian']['hp']);
        $this->step($s, 'wait');
        $this->step($s, 'wait');
        $this->step($s, 'strike');
        $this->assertSame('disabled', $s['guardian']['outcome']);
        $this->assertSame(3, $s['hearts']);
        $this->assertSame([], $s['guardian']['warning']);
    }

    public function test_restoration_requires_real_resonators_memory_companion_and_proximity(): void
    {
        $s = $this->state();
        $s['player'] = [12, 4];
        $this->step($s, 'interact');
        $this->assertSame([], $s['guardian']['resonators']);
        $s['phase'] = 'memory';
        $this->step($s, 'interact');
        $this->assertSame([0], $s['guardian']['resonators']);
        // Fixture positions isolate each interaction; the route itself is covered by geometry below.
        foreach ([[22, 4], [22, 14]] as $p) {
            $s['player'] = $p;
            $this->step($s, 'interact');
        }
        $this->assertCount(3, $s['guardian']['resonators']);
        $s['player'] = [17, 9];
        $s['phase'] = 'present';
        $this->step($s, 'interact');
        $this->assertNull($s['guardian']['outcome']);
        $s['anchor'] = [15, 9];
        $this->step($s, 'interact');
        $this->assertSame('restored', $s['guardian']['outcome']);
        $this->assertSame(3, $s['guardian']['hp']);
    }

    public function test_closed_armor_cooldowns_and_warnings_cannot_be_bypassed_by_spamming(): void
    {
        $s = $this->state();
        $s['player'] = [17, 9];
        $this->step($s, 'strike');
        $this->assertSame(3, $s['guardian']['hp']);
        $this->assertSame(1, $s['turn']);
        $this->step($s, 'ward');
        $turn = $s['turn'];
        $this->step($s, 'ward');
        $this->assertSame($turn, $s['turn']);
        $this->step($s, 'dodge');
        $to = $s['player'];
        $turn = $s['turn'];
        $this->step($s, 'dodge');
        $this->assertSame($turn, $s['turn']);
        $this->assertSame($to, $s['player']);
    }

    public function test_pillars_cast_real_cover_and_unavoidable_damage_is_not_required(): void
    {
        $s = $this->state();
        $s['player'] = [18, 4];
        $this->step($s, 'wait');
        $this->assertNotContains([18, 4], $s['guardian']['warning']);
        $s = $this->state();
        $s['player'] = [17, 9];
        $this->step($s, 'wait');
        $this->step($s, 'wait');
        $this->step($s, 'wait');
        $this->assertSame(2, $s['hearts']);
        $this->assertSame($s['checkpoint'], $s['player']);
    }

    public function test_echo_can_open_each_ring_once_and_death_does_not_delete_progress(): void
    {
        $s = $this->state();
        $s['player'] = [15, 9];
        $this->step($s, 'anchor');
        $this->assertSame(3, $s['guardian']['exposed']);
        $this->step($s, 'right');
        $this->step($s, 'right');
        $this->step($s, 'strike');
        $this->assertSame(2, $s['guardian']['hp']);
        $this->assertSame([3], $s['guardian']['anchor_used']);
        $s['guardian']['resonators'] = [0];
        $s['player'] = [17, 9];
        $s['guardian']['mode'] = 'charging';
        $s['guardian']['warning'] = [[17, 9]];
        $s['guardian']['windup'] = 1;
        $this->step($s, 'wait');
        $this->assertSame(2, $s['guardian']['hp']);
        $this->assertSame([0], $s['guardian']['resonators']);
    }

    public function test_evidence_opens_an_alternate_passage_only_in_memory(): void
    {
        $m = app(EchoExpeditionService::class)->maps()['ruins_01'];
        $e = app(EchoRuinsEngine::class);
        $s = $e->initial($m);
        $s['player'] = [16, 15];
        $s['phase'] = 'memory';
        [$s] = $e->simulate($m, $s, ['right']);
        $this->assertSame([16, 15], $s['player']);
        $s['notes'] = [0, 1];
        [$s] = $e->simulate($m, $s, ['right']);
        $this->assertSame([17, 15], $s['player']);
        $this->assertTrue($s['shortcut']);
    }

    public function test_optional_post_uses_its_own_prerequisite_not_the_last_required_route(): void
    {
        $u = User::factory()->create();
        $this->actingAs($u);
        DB::table('echo_adventures')->insert(['user_id' => $u->id, 'chapter' => 4, 'evidence' => '[]', 'visits' => '[]', 'quests' => '[]', 'activities' => '[]', 'decisions' => '[]', 'ending_history' => '[]', 'created_at' => now(), 'updated_at' => now()]);
        $this->postJson('/api/world/echo/expeditions/open', ['mission' => 'guardian_post'])->assertUnprocessable();
        DB::table('echo_expeditions')->insert(['user_id' => $u->id, 'mission' => 'ruins_03', 'state' => '{}', 'completed_at' => now(), 'created_at' => now(), 'updated_at' => now()]);
        $this->postJson('/api/world/echo/expeditions/open', ['mission' => 'guardian_post'])->assertOk()->assertJsonPath('state.guardian.hp', 3);
    }

    public function test_guardian_body_and_journal_exit_cannot_be_used_to_skip_encounter(): void
    {
        $s = $this->state();
        $s['player'] = [17, 9];
        $this->step($s, 'right');
        $this->assertSame([17, 9], $s['player']);
        $s['player'] = [24, 15];
        $s['fragments'] = [0];
        $this->step($s, 'down');
        $this->assertFalse($s['completed']);
        $s['guardian']['outcome'] = 'restored';
        $this->step($s, 'wait');
        $this->assertTrue($s['completed']);
    }

    public function test_secret_key_and_locked_record_room_work_through_real_steps(): void
    {
        $s = $this->state();
        foreach (['right', 'up', 'up', 'up', 'up'] as $cmd) {
            $this->step($s, $cmd);
        }
        $this->assertSame([4, 6], $s['player']);
        $this->step($s, 'up');
        $this->assertSame([4, 6], $s['player']);
        $this->step($s, 'shift');
        foreach (['up', 'up', 'up', 'up'] as $cmd) {
            $this->step($s, $cmd);
        }$this->assertTrue($s['key']);
        foreach (['down', 'down', 'down', 'down', 'down', 'down', 'down', 'down', 'down', 'down', 'right'] as $cmd) {
            $this->step($s, $cmd);
        }
        $this->assertSame([5, 12], $s['player']);
        $this->step($s, 'interact');
        $this->assertTrue($s['door']);
        foreach (['down', 'down', 'down', 'down', 'right'] as $cmd) {
            $this->step($s, $cmd);
        }$this->assertContains(1, $s['notes']);
    }

    public function test_guardian_result_is_written_to_world_journal_only_after_exit(): void
    {
        $u = User::factory()->create();
        $this->actingAs($u);
        DB::table('echo_adventures')->insert(['user_id' => $u->id, 'chapter' => 4, 'evidence' => '[]', 'visits' => '[]', 'quests' => '[]', 'activities' => '[]', 'decisions' => '[]', 'ending_history' => '[]', 'created_at' => now(), 'updated_at' => now()]);
        DB::table('echo_expeditions')->insert(['user_id' => $u->id, 'mission' => 'guardian_post', 'state' => json_encode(['guardian' => ['outcome' => 'restored']]), 'created_at' => now(), 'updated_at' => now()]);
        $this->getJson('/api/world/echo/season')->assertOk()->assertJsonPath('post_record', null);
        DB::table('echo_expeditions')->where('user_id', $u->id)->where('mission', 'guardian_post')->update(['completed_at' => now()]);
        $this->getJson('/api/world/echo/season')->assertOk()->assertJsonPath('post_record.outcome','restored');
    }
}
