<?php

namespace Tests\Feature;

use App\Domains\Players\Services\EchoChronicleService;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class EchoChronicleTest extends TestCase
{
    use RefreshDatabase;

    private function player(int $chapter = 9): User
    {
        $u = User::factory()->create();
        $this->actingAs($u);
        DB::table('echo_adventures')->insert(['user_id' => $u->id, 'chapter' => $chapter, 'evidence' => '[]', 'visits' => '[]', 'quests' => '[]', 'activities' => '[]', 'decisions' => json_encode([2 => 'invite', 7 => 'listen']), 'ending_history' => '[]', 'created_at' => now(), 'updated_at' => now()]);

        return $u;
    }

    private function runFor(User $u, string $mission, array $notes = []): void
    {
        DB::table('echo_expeditions')->insert(['user_id' => $u->id, 'mission' => $mission, 'state' => json_encode(['notes' => $notes]), 'completed_at' => now(), 'created_at' => now(), 'updated_at' => now()]);
    }

    public function test_unopened_stories_do_not_expose_dialogue_or_outcomes(): void
    {
        $u = $this->player(1);
        $data = $this->getJson('/api/world/echo/season')->assertOk()->json('chronicle');
        $this->assertCount(6, $data);
        foreach ($data as $t) {
            $this->assertFalse($t['unlocked']);
            $this->assertEmpty($t['lines']);
            $this->assertEmpty($t['options']);
            $this->assertEmpty($t['response']);
        }
        $this->postJson('/api/world/echo/season/conversation', ['key' => 'ivar', 'choice' => 'testimony'])->assertUnprocessable();
    }

    public function test_found_evidence_unlocks_choices_without_leaking_unselected_responses(): void
    {
        $u = $this->player();
        $this->runFor($u, 'archive', [0]);
        $threads = app(EchoChronicleService::class)->state($u, DB::table('echo_adventures')->where('user_id', $u->id)->first());
        $renar = collect($threads)->firstWhere('key', 'renar');
        $lika = collect($threads)->firstWhere('key', 'lika');
        $this->assertTrue($renar['unlocked']);
        $this->assertFalse($lika['unlocked']);
        $this->assertArrayNotHasKey('lines', $renar['options'][0]);
        $result = $this->postJson('/api/world/echo/season/conversation', ['key' => 'renar', 'choice' => 'hearing'])->assertOk()->json('chronicle');
        $saved = collect($result)->firstWhere('key', 'renar');
        $this->assertSame('hearing', $saved['choice']);
        $this->assertNotEmpty($saved['response']);
    }

    public function test_answer_is_idempotent_preserves_main_choices_and_cannot_be_rewritten(): void
    {
        $u = $this->player();
        $this->runFor($u, 'prison');
        $body = ['key' => 'ivar', 'choice' => 'testimony'];
        $this->postJson('/api/world/echo/season/conversation', $body)->assertOk();
        $this->postJson('/api/world/echo/season/conversation', $body)->assertOk();
        $this->postJson('/api/world/echo/season/conversation', ['key' => 'ivar', 'choice' => 'reconstruct'])->assertUnprocessable();
        $d = json_decode(DB::table('echo_adventures')->where('user_id', $u->id)->value('decisions'), true);
        $this->assertSame('invite', $d[2]);
        $this->assertSame('listen', $d[7]);
        $this->assertSame('testimony', $d['thread_ivar']['choice']);
        $other = $this->player();
        $this->postJson('/api/world/echo/season/conversation', $body)->assertUnprocessable();
    }

    public function test_reactions_do_not_rewrite_prior_chapters_or_reveal_unknown_endings(): void
    {
        $u = $this->player(9);
        $this->runFor($u, 'archive');
        $s = app(EchoChronicleService::class);
        $s->choose($u, 'renar', 'commission');
        $row = DB::table('echo_adventures')->where('user_id', $u->id)->first();
        $this->assertEmpty($s->echoes($row, 7, 'outro'));
        $this->assertNotEmpty($s->echoes($row, 10, 'outro', 'morning'));
        $this->assertEmpty($s->echoes($row, 10, 'outro', 'silence'));
        $this->assertEmpty($s->echoes($row, 10, 'intro'));
    }

    public function test_postgame_reflections_do_not_change_the_already_selected_finale(): void
    {
        $u = $this->player(11);
        $this->runFor($u, 'mill', [0, 1]);
        DB::table('echo_adventures')->where('user_id', $u->id)->update(['completed_at' => now(), 'ending' => 'departure']);
        $s = app(EchoChronicleService::class);
        $s->choose($u, 'echo', 'ordinary');
        $row = DB::table('echo_adventures')->where('user_id', $u->id)->first();
        $this->assertEmpty($s->echoes($row, 10, 'outro', 'departure'));
        $this->assertSame('Письмо Эхо', $s->echoes($row, 10, 'epilogue', 'departure')[0]['speaker']);
    }

    public function test_silence_blocks_new_conversations_and_leaves_saved_archive_readable(): void
    {
        $u = $this->player();
        $this->runFor($u, 'prison');
        $s = app(EchoChronicleService::class);
        $s->choose($u, 'ivar', 'reconstruct');
        DB::table('echo_adventures')->where('user_id', $u->id)->update(['completed_at' => now(), 'ending' => 'silence']);
        $this->runFor($u, 'archive', [0, 1]);
        $this->postJson('/api/world/echo/season/conversation', ['key' => 'renar', 'choice' => 'hearing'])->assertUnprocessable();
        $threads = $this->getJson('/api/world/echo/season')->assertOk()->json('chronicle');
        $this->assertTrue(collect($threads)->firstWhere('key','ivar')['unlocked']);
        $this->assertFalse(collect($threads)->firstWhere('key','ivar')['can_choose']);
    }
}
