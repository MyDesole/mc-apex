<?php

namespace Tests\Feature;

use App\Domains\Tiers\Models\TierTest;
use App\Domains\Tiers\Models\TierTestMessage;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

final class StaffAccessAndTierAuditTest extends TestCase
{
    use RefreshDatabase;

    private User $owner;
    private User $other;

    protected function setUp(): void
    {
        parent::setUp();
        $this->owner = User::factory()->create(['role' => 'user', 'username' => 'MyDesole']);
        $this->other = User::factory()->create(['role' => 'curator']);
        config(['dot_inbox.owner_id' => $this->owner->id]);
    }

    public function test_owner_can_grant_and_revoke_only_scoped_access(): void
    {
        $path = '/api/admin/staff-permissions/';
        $this->getJson('/api/admin/testers/tests')->assertUnauthorized();
        $this->actingAs($this->other)->getJson('/api/admin/testers/tests')->assertForbidden();
        $this->getJson('/api/admin/staff-permissions')->assertForbidden();
        $this->putJson($path.$this->other->id, ['permissions' => ['testers']])->assertForbidden();

        $this->actingAs($this->owner)->getJson('/api/admin/staff-permissions')->assertOk()
            ->assertJsonPath('users.data.0.id', $this->other->id);
        $this->putJson($path.$this->owner->id, ['permissions' => []])->assertUnprocessable();
        $this->putJson($path.$this->other->id, ['permissions' => ['server']])->assertUnprocessable();
        $this->putJson($path.$this->other->id, ['permissions' => ['testers']])->assertOk()
            ->assertJsonPath('permissions.0', 'testers');

        $this->actingAs($this->other)->getJson('/api/admin/testers/tests')->assertOk();
        $this->getJson('/api/admin/testers/settings')->assertForbidden();
        $this->getJson('/api/admin/testers/payouts')->assertForbidden();
        $this->getJson('/api/admin/server/fm/tree')->assertForbidden();
        $this->postJson('/api/admin/users/'.$this->owner->id.'/temporary-password')->assertForbidden();
        $this->postJson('/api/admin/users/'.$this->other->id.'/role', ['role' => 'admin'])->assertForbidden();
        $this->getJson('/api/auth/me')->assertOk()->assertJsonPath('user.staff_access.owner', false)
            ->assertJsonPath('user.staff_access.permissions.0', 'testers');

        $this->actingAs($this->owner)->putJson($path.$this->other->id, ['permissions' => []])->assertOk()
            ->assertJsonPath('permissions', []);
        $this->actingAs($this->other)->getJson('/api/admin/testers/tests')->assertForbidden();
        $this->assertDatabaseHas('moderation_logs', ['actor_id' => $this->owner->id, 'action' => 'user.staff_permissions']);
    }

    public function test_claim_history_and_chat_are_scoped_and_do_not_mark_chat_read(): void
    {
        $player = User::factory()->create();
        $tester = User::factory()->create(['role' => 'tester']);
        $test = TierTest::create(['user_id' => $player->id, 'mode' => 'pvp', 'status' => 'pending']);
        $otherTest = TierTest::create(['user_id' => $this->other->id, 'mode' => 'pvp', 'status' => 'pending']);
        $history = '/api/admin/testers/tests/'.$test->id;

        $this->actingAs($tester)->postJson('/api/tester/tier-tests/'.$test->id.'/claim')->assertSuccessful();
        $this->postJson('/api/tester/tier-tests/'.$test->id.'/unclaim')->assertSuccessful();
        $message = TierTestMessage::create(['tier_test_id' => $test->id, 'user_id' => $player->id, 'body' => 'Когда можем сыграть?']);
        TierTestMessage::create(['tier_test_id' => $otherTest->id, 'user_id' => $player->id, 'body' => 'другая заявка']);

        $this->actingAs($this->other)->getJson($history.'/messages')->assertForbidden();
        $this->getJson('/api/tier-tests/'.$test->id.'/chat')->assertForbidden();
        $this->actingAs($this->owner)->getJson($history.'/events')->assertOk()
            ->assertJsonCount(2, 'data')
            ->assertJsonPath('data.0.action', 'released')
            ->assertJsonPath('data.1.action', 'claimed')
            ->assertJsonPath('data.1.actor_name', $tester->username);
        $this->getJson($history.'/messages')->assertOk()
            ->assertJsonCount(1, 'data')
            ->assertJsonPath('data.0.body', 'Когда можем сыграть?')
            ->assertJsonPath('data.0.username', $player->username)
            ->assertJsonMissingPath('data.0.read_at');
        $this->assertNull($message->fresh()->read_at);

        $this->actingAs($this->other)->putJson($history.'/assignment', ['tester' => $tester->username])->assertForbidden();
        $this->actingAs($this->owner)->putJson($history.'/assignment', ['tester' => $tester->username])->assertOk();
        $this->getJson('/api/admin/testers/tests?search='.$tester->username)->assertOk()
            ->assertJsonPath('data.0.claimer.username', $tester->username)
            ->assertJsonMissingPath('data.0.contact_value');
        $this->getJson($history.'/events')->assertOk()
            ->assertJsonPath('data.0.action', 'staff_assigned')
            ->assertJsonPath('data.0.actor_name', $this->owner->username)
            ->assertJsonPath('data.0.subject_name', $tester->username);
        $this->putJson($history.'/assignment', ['tester' => null])->assertOk();
        $this->assertNull($test->fresh()->claimed_by);
    }
}
