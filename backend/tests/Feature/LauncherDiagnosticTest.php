<?php

namespace Tests\Feature;

use App\Domains\Chat\Models\MessageAttachment;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Storage;
use Illuminate\Support\Str;
use Tests\TestCase;

class LauncherDiagnosticTest extends TestCase
{
    use RefreshDatabase;

    public function test_report_is_private_and_sent_once_only_to_mydesole(): void
    {
        Storage::fake('local');
        Storage::fake('public');
        $developer = User::factory()->create(['username' => 'MyDesole']);
        $sender = User::factory()->create();
        $outsider = User::factory()->create();
        $data = ['report_id' => (string) Str::uuid(), 'report' => 'Error test Authorization: Bearer secret-token', 'launcher_version' => '0.9.3', 'expected_user_id' => $sender->id];
        $this->postJson('/api/launcher/diagnostics', $data)->assertUnauthorized();
        $this->actingAs($sender)->postJson('/api/launcher/diagnostics', $data)->assertOk()->assertJsonPath('recipient', 'MyDesole');
        $this->postJson('/api/launcher/diagnostics', $data)->assertOk();
        $this->assertDatabaseCount('messages', 1);
        $this->assertDatabaseCount('message_attachments', 1);
        $attachment = MessageAttachment::first();
        Storage::disk('local')->assertExists($attachment->path);
        Storage::disk('public')->assertMissing($attachment->path);
        $this->assertStringNotContainsString('secret-token', Storage::disk('local')->get($attachment->path));
        $this->assertStringContainsString('/api/chat/attachments/', $attachment->url);
        $this->get('/api/chat/attachments/'.$attachment->id.'/download')->assertOk();
        $this->actingAs($developer)->get('/api/chat/attachments/'.$attachment->id.'/download')->assertOk();
        $this->actingAs($outsider)->getJson('/api/chat/attachments/'.$attachment->id.'/download')->assertForbidden();
    }

    public function test_missing_recipient_or_changed_account_never_sends_a_report(): void
    {
        Storage::fake('local');
        $sender = User::factory()->create();
        $data = ['report_id' => (string) Str::uuid(), 'report' => 'test', 'launcher_version' => '0.9.3', 'expected_user_id' => $sender->id + 1];
        $this->actingAs($sender)->postJson('/api/launcher/diagnostics', $data)->assertConflict();
        $data['expected_user_id'] = $sender->id;
        $this->postJson('/api/launcher/diagnostics', $data)->assertStatus(503);
        $this->assertDatabaseCount('messages', 0);
    }

    public function test_developer_can_save_their_own_report_in_personal_log_conversation(): void
    {
        Storage::fake('local');
        $developer = User::factory()->create(['username' => 'MyDesole']);
        $this->actingAs($developer)->postJson('/api/launcher/diagnostics', ['report_id' => (string) Str::uuid(), 'report' => 'self test', 'launcher_version' => '0.9.3', 'expected_user_id' => $developer->id])->assertOk();
        $this->assertDatabaseHas('conversations', ['title' => 'Логи клиента']);
    }
}
