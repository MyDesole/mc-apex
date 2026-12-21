<?php

namespace Tests\Feature;

use App\Domains\Moderation\Models\Report;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class MinecraftReportTest extends TestCase
{
    use RefreshDatabase;

    private function payload(): array
    {
        return ['reporter' => 'Reporter', 'target' => 'Target', 'reason' => 'reach', 'world' => 'pr_lobby', 'x' => 12.5, 'y' => 64, 'z' => -10];
    }

    private function players(): void
    {
        config(['services.minecraft.server_key' => 'report-key']);
        User::factory()->create(['minecraft_username' => 'Reporter']);
        User::factory()->create(['minecraft_username' => 'Target']);
    }

    public function test_report_requires_server_key_and_saves_to_existing_moderation_queue(): void
    {
        $this->players();
        $this->postJson('/api/minecraft/reports', $this->payload())->assertForbidden();
        $id = $this->withHeaders(['X-Minecraft-Server-Key' => 'report-key'])->postJson('/api/minecraft/reports', $this->payload())->assertCreated()
            ->assertJsonPath('created', true)->assertJsonPath('report.status', 'open')->json('report.id');
        $report = Report::findOrFail($id);
        $this->assertSame('user', $report->subject_type);
        $this->assertSame('cheating', $report->reason);
        $this->assertSame('Reach', $report->comment);
        $this->assertStringContainsString('[Minecraft]', $report->snapshot);
        $this->assertStringContainsString('pr_lobby', $report->snapshot);
        $this->assertStringContainsString('12.5, 64, -10', $report->snapshot);
        $this->assertFalse((bool) $report->target->is_banned);
        $this->assertDatabaseCount('notifications', 0);
    }

    public function test_duplicates_are_idempotent_and_minute_cooldown_survives_plugin_restart(): void
    {
        $this->players();
        User::factory()->create(['minecraft_username' => 'TargetTwo']);
        $this->withHeaders(['X-Minecraft-Server-Key' => 'report-key']);
        $id = $this->postJson('/api/minecraft/reports', $this->payload())->assertCreated()->json('report.id');
        $this->postJson('/api/minecraft/reports', [...$this->payload(), 'reporter' => 'reporter', 'target' => 'TARGET'])->assertOk()
            ->assertJsonPath('created', false)->assertJsonPath('report.id', $id);
        $this->assertDatabaseCount('reports', 1);
        $this->postJson('/api/minecraft/reports', [...$this->payload(), 'target' => 'TargetTwo'])->assertStatus(429);
        $this->travel(61)->seconds();
        $this->postJson('/api/minecraft/reports', [...$this->payload(), 'target' => 'TargetTwo', 'reason' => 'insult', 'comment' => 'Описание'])->assertCreated();
        $this->assertDatabaseHas('reports', ['reason' => 'insult', 'comment' => 'Оскорбления: Описание']);
    }

    public function test_self_unknown_and_banned_reporters_and_invalid_fields_are_rejected(): void
    {
        $this->players();
        $this->withHeaders(['X-Minecraft-Server-Key' => 'report-key']);
        $this->postJson('/api/minecraft/reports', [...$this->payload(), 'target' => 'Reporter'])->assertUnprocessable();
        $this->postJson('/api/minecraft/reports', [...$this->payload(), 'target' => 'Missing'])->assertNotFound();
        foreach ([['reason' => 'unknown'], ['comment' => str_repeat('а', 501)], ['reporter' => 'Bad Name'], ['world' => "pr\nworld"], ['x' => 999999999]] as $override) {
            $this->postJson('/api/minecraft/reports', [...$this->payload(), ...$override])->assertUnprocessable();
        }
        User::where('minecraft_username', 'Reporter')->update(['is_banned' => true]);
        $this->postJson('/api/minecraft/reports', $this->payload())->assertForbidden();
        $this->assertDatabaseCount('reports', 0);
    }

    public function test_report_is_visible_and_resolvable_in_existing_admin_queue(): void
    {
        $this->players();
        $id = $this->withHeaders(['X-Minecraft-Server-Key' => 'report-key'])->postJson('/api/minecraft/reports', $this->payload())->assertCreated()->json('report.id');
        $admin = User::factory()->create(['role' => 'admin']);
        $this->actingAs($admin)->getJson('/api/admin/reports')->assertOk()->assertJsonPath('data.0.id', $id)
            ->assertJsonPath('data.0.reason_label', 'Читы');
        $this->postJson('/api/admin/reports/'.$id.'/resolve', ['action' => 'dismiss', 'note' => 'Проверено'])->assertOk();
        $this->assertDatabaseHas('reports', ['id' => $id, 'status' => 'dismissed', 'moderator_id' => $admin->id]);
        $this->assertFalse((bool) User::where('minecraft_username', 'Target')->firstOrFail()->is_banned);
        $this->assertDatabaseCount('notifications', 1);
    }
}
