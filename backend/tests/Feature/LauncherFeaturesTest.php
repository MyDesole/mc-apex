<?php

namespace Tests\Feature;

use App\Domains\Friends\Models\Friendship;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class LauncherFeaturesTest extends TestCase
{
    use RefreshDatabase;

    public function test_cloud_preferences_are_private_and_reject_launcher_secrets(): void
    {
        $owner = User::factory()->create();
        $other = User::factory()->create();
        $this->getJson('/api/launcher/preferences')->assertUnauthorized();
        $this->actingAs($owner)->putJson('/api/launcher/preferences', ['preferences' => ['hud' => ['fps' => true], 'appearance' => ['crosshairSize' => 6]]])->assertOk();
        $this->getJson('/api/launcher/preferences')->assertJsonPath('preferences.appearance.crosshairSize', 6);
        $this->putJson('/api/launcher/preferences', ['preferences' => ['javaPath' => '/secret']])->assertUnprocessable();
        $this->actingAs($other)->getJson('/api/launcher/preferences')->assertJsonPath('preferences', null);
    }

    public function test_invites_require_friendship_and_linked_accounts_and_can_only_be_accepted_once_by_recipient(): void
    {
        $sender = User::factory()->create(['minecraft_username' => 'InviteSender']);
        $target = User::factory()->create(['minecraft_username' => 'InviteTarget']);
        $stranger = User::factory()->create(['minecraft_username' => 'Stranger']);
        $this->actingAs($sender)->postJson('/api/launcher/invites', ['user_id' => $target->id, 'kind' => 'party'])->assertForbidden();
        Friendship::create(['user_id' => $target->id, 'friend_id' => $sender->id, 'status' => 'accepted']);
        $id = $this->postJson('/api/launcher/invites', ['user_id' => $target->id, 'kind' => 'party'])->assertOk()->json('id');
        $this->actingAs($stranger)->postJson('/api/launcher/invites/'.$id.'/accept')->assertNotFound();
        $this->actingAs($target)->getJson('/api/launcher/invites')->assertOk()->assertJsonPath('invites.0.minecraft_username', 'InviteSender');
        $this->postJson('/api/launcher/invites/'.$id.'/accept')->assertJsonPath('kind', 'party')->assertJsonPath('nickname', 'InviteSender');
        $this->postJson('/api/launcher/invites/'.$id.'/accept')->assertNotFound();
    }

    public function test_expired_invites_cannot_be_accepted(): void
    {
        $sender = User::factory()->create(['minecraft_username' => 'InviteSender']);
        $target = User::factory()->create(['minecraft_username' => 'InviteTarget']);
        Friendship::create(['user_id' => $sender->id, 'friend_id' => $target->id, 'status' => 'accepted']);
        $id = $this->actingAs($sender)->postJson('/api/launcher/invites', ['user_id' => $target->id, 'kind' => 'duel'])->json('id');
        $this->travel(91)->seconds();
        $this->actingAs($target)->getJson('/api/launcher/invites')->assertOk()->assertJsonCount(0, 'invites');
        $this->postJson('/api/launcher/invites/'.$id.'/accept')->assertNotFound();
        $this->assertSame(1, DB::table('launcher_invites')->count());
    }
}
