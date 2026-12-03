<?php

namespace Tests\Feature;

use App\Domains\Tiers\Models\TierTest;
use App\Domains\Users\Models\User;
use App\Domains\Users\Support\StaffAccess;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

final class StaffPermissionGranularityTest extends TestCase
{
    use RefreshDatabase;

    private User $owner;

    protected function setUp(): void
    {
        parent::setUp();
        $this->owner = User::factory()->create();
        config(['dot_inbox.owner_id' => $this->owner->id]);
    }

    private function grant(User $user, array $permissions): void
    {
        $this->actingAs($this->owner)
            ->putJson('/api/admin/staff-permissions/'.$user->id, ['permissions' => $permissions])
            ->assertOk();
        $this->actingAs($user);
    }

    public function test_tier_list_does_not_grant_calendar_chat_history_or_assignment(): void
    {
        $staff = User::factory()->create();
        $player = User::factory()->create();
        $test = TierTest::create(['user_id' => $player->id, 'mode' => 'pvp', 'status' => 'pending']);
        $url = '/api/admin/testers/tests/'.$test->id;

        $this->grant($staff, ['testers']);
        $this->getJson('/api/admin/testers/tests')->assertOk();
        $this->getJson('/api/admin/testers/calendar')->assertForbidden();
        $this->getJson($url.'/messages')->assertForbidden();
        $this->getJson($url.'/events')->assertForbidden();
        $this->getJson('/api/tier-tests/'.$test->id.'/chat')->assertForbidden();
        $this->putJson($url.'/assignment', ['tester' => null])->assertForbidden();

        $this->grant($staff, ['testers', 'tester-events']);
        $this->getJson($url.'/events')->assertOk();
        $this->getJson($url.'/messages')->assertForbidden();

        $this->actingAs($this->owner)->putJson('/api/admin/staff-permissions/'.$staff->id, [
            'permissions' => ['tester-chat'],
        ])->assertUnprocessable();
    }

    public function test_rates_can_be_read_without_editing_and_legacy_grants_remain_effective(): void
    {
        $staff = User::factory()->create();
        DB::table('staff_permissions')->insert(['user_id' => $staff->id, 'permission' => 'tester-rates']);
        $settings = ['pay_rub' => 25, 'pay_coins' => 100, 'tier_multipliers' => ['A' => 1.5]];
        $url = '/api/admin/testers/settings';
        $this->actingAs($staff)->putJson($url, $settings)->assertOk();

        $this->grant($staff, ['tester-rates']);
        $this->getJson($url)->assertOk();
        $this->putJson($url, $settings)->assertForbidden();

        $this->grant($staff, ['tester-rates', 'tester-rates-edit']);
        $this->putJson($url, $settings)->assertOk();
    }

    public function test_bridge_permissions_can_be_delegated_and_override_role_defaults(): void
    {
        $staff = User::factory()->create(['role' => 'bridge_curator']);
        $this->actingAs($staff)->getJson('/api/bridge-review/submissions')->assertOk();
        $this->getJson('/api/bridge-curator/techniques')->assertOk();

        $this->grant($staff, ['bridge-queue']);
        $this->getJson('/api/bridge-review/submissions')->assertOk();
        $this->getJson('/api/bridge-review/history')->assertForbidden();
        $this->getJson('/api/bridge-review/ranks')->assertForbidden();
        $this->getJson('/api/bridge-curator/techniques')->assertForbidden();
        $this->getJson('/api/auth/me')->assertJsonPath('user.staff_access.panel', false);

        $player = User::factory()->create();
        $this->grant($player, ['bridge-history']);
        $this->getJson('/api/bridge-review/history')->assertOk();
        $this->getJson('/api/bridge-review/submissions')->assertForbidden();
    }

    public function test_tester_access_can_be_given_and_revoked_independently_of_role(): void
    {
        $tester = User::factory()->create(['role' => 'tester']);
        $player = User::factory()->create();
        $this->grant($tester, []);
        $this->getJson('/api/tester/tier-tests')->assertForbidden();
        $this->assertFalse($tester->isTester());

        $this->grant($player, ['tier-conduct']);
        $this->getJson('/api/tester/tier-tests')->assertOk();
        $this->assertTrue($player->isTester());
        $this->assertEqualsCanonicalizing(
            [$player->id, $this->owner->id],
            StaffAccess::eligible(User::query(), 'tier-conduct')->pluck('id')->all(),
        );
    }
}
