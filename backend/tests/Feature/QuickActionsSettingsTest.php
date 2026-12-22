<?php

namespace Tests\Feature;

use App\Domains\Core\Models\SiteSetting;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class QuickActionsSettingsTest extends TestCase
{
    use RefreshDatabase;

    public function test_defaults_follow_winter_availability_and_can_be_disabled(): void
    {
        config(['winter.enabled' => true, 'winter.ends_at' => '2099-01-08 00:00:00']);
        $this->getJson('/api/site')->assertOk()->assertJsonPath('quick_actions_event.path', '/winter');
        SiteSetting::set('quick_event_enabled', false, 'bool', 'quick_actions');
        $this->getJson('/api/site')->assertJsonPath('quick_actions_event', null);
    }

    public function test_only_authorized_staff_can_edit_event_and_public_data_updates_immediately(): void
    {
        $owner = User::factory()->create();
        config(['dot_inbox.owner_id' => $owner->id]);
        $data = ['quick_actions' => ['quick_event_enabled' => true, 'quick_event_title' => 'Турнир', 'quick_event_path' => '/tournaments?season=2', 'quick_event_description' => 'Финал в воскресенье']];
        $other = User::factory()->create();
        $this->actingAs($other)->putJson('/api/admin/site-settings', $data)->assertForbidden();
        $this->actingAs($owner)->getJson('/api/admin/site-settings')->assertOk()->assertJsonStructure(['quick_actions' => ['quick_event_enabled', 'quick_event_title', 'quick_event_path', 'quick_event_description']]);
        $this->putJson('/api/admin/site-settings', $data)->assertOk();
        $this->getJson('/api/site')->assertJsonPath('quick_actions_event.title', 'Турнир')
            ->assertJsonPath('quick_actions_event.path', '/tournaments?season=2');
    }

    public function test_event_does_not_accept_script_external_or_malformed_paths(): void
    {
        $owner = User::factory()->create();
        config(['dot_inbox.owner_id' => $owner->id]);
        $this->actingAs($owner);
        foreach (['javascript:alert(1)', '//evil.test', '/\\evil.test', '/path with space', '/'.chr(10).'winter'] as $path) {
            $this->putJson('/api/admin/site-settings', ['quick_actions' => [
                'quick_event_enabled' => true, 'quick_event_title' => 'Ивент', 'quick_event_path' => $path,
            ]])->assertUnprocessable()->assertJsonValidationErrors('quick_actions.quick_event_path');
        }
        $this->putJson('/api/admin/site-settings', ['quick_actions' => ['quick_event_enabled' => true]])->assertUnprocessable();
    }
}
