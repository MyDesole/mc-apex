<?php

namespace Tests\Feature;

use App\Domains\Tiers\Models\TierTest;
use App\Domains\Users\Models\User;
use App\Domains\Users\Support\StaffAccess;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Route;
use Tests\TestCase;

final class StaffAdminCoverageTest extends TestCase
{
    use RefreshDatabase;

    private function owner(): User
    {
        $owner = User::factory()->create();
        config(['dot_inbox.owner_id' => $owner->id]);

        return $owner;
    }

    private function grant(User $owner, User $staff, array $permissions): void
    {
        $this->actingAs($owner)->putJson('/api/admin/staff-permissions/'.$staff->id, ['permissions' => $permissions])->assertOk();
        $this->actingAs($staff);
    }

    public function test_every_existing_admin_route_has_a_delegatable_permission(): void
    {
        foreach (Route::getRoutes() as $route) {
            if (! str_starts_with($route->uri(), 'api/admin/') || $route->uri() === 'api/admin/counters') {
                continue;
            }
            foreach (array_diff($route->methods(), ['HEAD']) as $method) {
                $url = preg_replace('/\{[^}]+\}/', '2', $route->uri());
                $request = Request::create('/'.$url, $method);
                $bound = clone $route;
                $bound->bind($request);
                if (str_contains($route->uri(), '{action}')) {
                    $bound->setParameter('action', 'restart');
                }
                $request->setRouteResolver(fn () => $bound);

                $permission = StaffAccess::adminPermission($request);
                $this->assertNotNull($permission, $method.' '.$route->uri());
                $this->assertArrayHasKey($permission, StaffAccess::LABELS, $route->uri());
                $this->assertContains($permission, array_merge(...array_column(StaffAccess::GROUPS, 'keys')));
            }
        }
    }

    public function test_dossier_and_user_list_can_be_assigned_without_account_or_money_access(): void
    {
        $owner = $this->owner();
        $staff = User::factory()->create();
        $player = User::factory()->create();
        $this->grant($owner, $staff, ['users', 'dossier']);

        $this->getJson('/api/admin/users')->assertOk();
        $this->getJson('/api/admin/players/search?q='.$player->username)->assertOk();
        $this->getJson('/api/admin/users/'.$player->id.'/dossier')->assertOk()->assertJsonPath('user.id', $player->id);
        $this->getJson('/api/auth/me')->assertJsonPath('user.staff_access.panel', true);
        $this->postJson('/api/admin/users/'.$player->id.'/rename', ['username' => 'ChangedName'])->assertForbidden();
        $this->postJson('/api/admin/users/'.$player->id.'/coins', ['amount' => 100])->assertForbidden();
        $this->getJson('/api/admin/users/'.$player->id.'/inventory')->assertForbidden();
        $this->assertDatabaseHas('users', ['id' => $player->id, 'username' => $player->username]);
    }

    public function test_explicit_account_access_works_and_cannot_change_the_owner(): void
    {
        $owner = $this->owner();
        $staff = User::factory()->create();
        $player = User::factory()->create(['role' => 'tester']);
        $this->grant($owner, $staff, ['dossier', 'user-account']);

        $this->postJson('/api/admin/users/'.$player->id.'/rename', ['username' => 'RenamedPlayer'])->assertOk();
        $this->assertDatabaseHas('users', ['id' => $player->id, 'username' => 'RenamedPlayer']);
        $this->assertDatabaseHas('moderation_logs', ['actor_id' => $staff->id, 'target_user_id' => $player->id, 'action' => 'user.rename']);
        $this->postJson('/api/admin/users/'.$owner->id.'/rename', ['username' => 'OwnerChanged'])->assertForbidden();
        $this->getJson('/api/admin/staff-roles')->assertForbidden();
    }

    public function test_access_management_is_an_explicit_permission_and_can_be_revoked(): void
    {
        $owner = $this->owner();
        $staff = User::factory()->create();
        $player = User::factory()->create();
        $this->grant($owner, $staff, ['staff-permissions']);

        $roleId = $this->postJson('/api/admin/staff-roles', ['name' => 'Досье', 'permissions' => ['dossier']])->assertCreated()->json('id');
        $this->putJson('/api/admin/staff-roles/users/'.$player->id, ['role_ids' => [$roleId], 'roles_only' => true])->assertOk();
        $this->assertDatabaseHas('staff_role_users', ['user_id' => $player->id, 'staff_role_id' => $roleId]);
        $this->actingAs($player)->getJson('/api/admin/users/'.$staff->id.'/dossier')->assertOk();
        $this->getJson('/api/admin/staff-roles')->assertForbidden();

        $this->grant($owner, $staff, []);
        $this->getJson('/api/admin/staff-roles')->assertForbidden();
    }

    public function test_dossier_alone_does_not_expose_unrelated_menu_counters_or_catalog_writes(): void
    {
        $owner = $this->owner();
        $staff = User::factory()->create();
        $this->grant($owner, $staff, ['dossier', 'user-achievements', 'user-items']);
        TierTest::create(['user_id' => $staff->id, 'mode' => 'pvp', 'status' => 'pending']);

        $this->getJson('/api/admin/counters')->assertOk()->assertExactJson(['reports' => 0, 'appeals' => 0, 'tests' => 0, 'support' => 0]);
        $this->getJson('/api/admin/achievements')->assertOk();
        $this->getJson('/api/admin/shop-items')->assertOk();
        $this->postJson('/api/admin/achievements', [])->assertForbidden();
        $this->postJson('/api/admin/shop-items', [])->assertForbidden();
        $this->getJson('/api/admin/dashboard')->assertForbidden();
    }
}
