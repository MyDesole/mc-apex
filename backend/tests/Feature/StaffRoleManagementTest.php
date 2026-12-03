<?php

namespace Tests\Feature;

use App\Domains\Server\Services\GameServerService;
use App\Domains\Users\Models\User;
use App\Domains\Users\Support\StaffAccess;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

final class StaffRoleManagementTest extends TestCase
{
    use RefreshDatabase;

    private User $owner;

    protected function setUp(): void
    {
        parent::setUp();
        $this->owner = User::factory()->create();
        config(['dot_inbox.owner_id' => $this->owner->id]);
    }

    private function role(string $name, array $permissions): int
    {
        return $this->actingAs($this->owner)->postJson('/api/admin/staff-roles', [
            'name' => $name, 'permissions' => $permissions,
        ])->assertCreated()->json('id');
    }

    private function assign(User $user, array $roles, bool $rolesOnly = false): void
    {
        $this->actingAs($this->owner)->putJson('/api/admin/staff-roles/users/'.$user->id, [
            'role_ids' => $roles, 'roles_only' => $rolesOnly,
        ])->assertOk();
    }

    public function test_role_changes_apply_to_members_and_preserve_legacy_access(): void
    {
        $user = User::factory()->create(['role' => 'tester']);
        $role = $this->role('Смена поддержки', ['tester-calendar']);
        $extra = $this->role('Форум', ['forum']);
        $this->assign($user, [$role, $extra]);

        $this->assertEqualsCanonicalizing(['tier-conduct', 'tester-calendar', 'forum'], StaffAccess::permissions($user));
        $this->actingAs($user)->getJson('/api/admin/testers/calendar')->assertOk();
        $this->getJson('/api/admin/staff-roles')->assertForbidden();
        $this->putJson('/api/admin/staff-roles/'.$role, ['name' => 'Перезапись', 'permissions' => []])->assertForbidden();
        $this->putJson('/api/admin/staff-roles/users/'.$user->id, ['role_ids' => [], 'roles_only' => true])->assertForbidden();

        $this->actingAs($this->owner)->getJson('/api/admin/staff-permissions?role_id='.$role)
            ->assertJsonPath('users.data.0.id', $user->id)
            ->assertJsonPath('users.data.0.base_permissions.0', 'tier-conduct');
        $this->putJson('/api/admin/staff-roles/'.$role, [
            'name' => 'Смена поддержки', 'permissions' => ['tester-calendar', 'tier-conduct'],
        ])->assertOk();
        $this->assign($user, [$role, $extra], true);
        $this->assertTrue(User::query()->eligibleTierTesters()->whereKey($user->id)->exists());
        $this->deleteJson('/api/admin/staff-roles/'.$role)->assertOk();

        $this->assertSame(['forum'], StaffAccess::permissions($user));
        $this->assertFalse(User::query()->eligibleTierTesters()->whereKey($user->id)->exists());
        $this->actingAs($user)->getJson('/api/admin/testers/calendar')->assertForbidden();

        $this->assign($user, [$extra]);
        $this->assertTrue(User::query()->eligibleTierTesters()->whereKey($user->id)->exists());
        $this->assertDatabaseHas('moderation_logs', ['action' => 'staff_role.delete']);
        $this->putJson('/api/admin/staff-roles/users/'.$this->owner->id, [
            'role_ids' => [$extra], 'roles_only' => true,
        ])->assertUnprocessable();
    }

    public function test_ranking_policy_controls_visibility_and_clan_power_without_removing_points(): void
    {
        $staff = User::factory()->create(['role' => 'moderator', 'rating_points' => 80]);
        $player = User::factory()->create(['role' => 'user', 'rating_points' => 60]);
        $clan = \App\Domains\Clan\Models\Clan::create(['name' => 'Ranking', 'tag' => 'RNK', 'leader_id' => $staff->id]);
        \App\Domains\Clan\Models\ClanMember::create(['clan_id' => $clan->id, 'user_id' => $staff->id, 'role' => 'leader']);
        \App\Domains\Clan\Models\ClanMember::create(['clan_id' => $clan->id, 'user_id' => $player->id, 'role' => 'member']);

        $include = $this->role('Допуск к рейтингу', []);
        $exclude = $this->role('Вне рейтинга', []);
        $this->assign($staff, [$include]);
        $this->getJson('/api/ranking')->assertJsonPath('data.0.id', $player->id);
        $this->assertTrue($staff->isUnranked());

        $this->putJson('/api/admin/staff-roles/'.$include, [
            'name' => 'Допуск к рейтингу', 'permissions' => [], 'ranking' => 'include',
        ])->assertOk();
        $this->putJson('/api/admin/staff-roles/'.$exclude, [
            'name' => 'Вне рейтинга', 'permissions' => [], 'ranking' => 'exclude',
        ])->assertOk();
        $this->assign($player, [$exclude]);
        $this->getJson('/api/ranking')->assertJsonCount(1, 'data')->assertJsonPath('data.0.id', $staff->id);
        $this->getJson('/api/clans?sort=rating')->assertOk()->assertJsonPath('data.0.avg_rating', 80);
        $this->assertFalse($staff->isUnranked());
        $this->assertTrue($player->isUnranked());
        $this->assertSame(40, (int) $clan->fresh()->power);

        $this->assign($staff, [$include, $exclude], true);
        $this->getJson('/api/ranking')->assertJsonCount(0, 'data');
        $this->assertTrue($staff->isUnranked());
        $this->assertSame(0, (int) $clan->fresh()->power);
        $this->assertSame(80, (int) $staff->fresh()->rating_points);

        $this->deleteJson('/api/admin/staff-roles/'.$exclude)->assertOk();
        $this->getJson('/api/ranking')->assertJsonCount(2, 'data')->assertJsonPath('data.1.id', $player->id);
        $this->assertSame(70, (int) $clan->fresh()->power);
    }

    public function test_server_roles_enforce_independent_actions_and_protect_owner_routes(): void
    {
        $this->mock(GameServerService::class, function ($server) {
            $server->shouldReceive('status')->once()->andReturn(['running' => true]);
            $server->shouldReceive('metrics')->once()->andReturn(['names' => ['Example'], 'tps' => 20]);
            $server->shouldReceive('restart')->once()->andReturn('restarted');
        });
        $user = User::factory()->create();

        $this->actingAs($this->owner)->postJson('/api/admin/staff-roles', [
            'name' => 'Incomplete', 'permissions' => ['server-restart'],
        ])->assertUnprocessable();

        $role = $this->role('Состояние и перезапуск', ['server-status', 'server-restart']);
        $this->assign($user, [$role]);
        $this->actingAs($user)->getJson('/api/auth/me')->assertJsonPath('user.staff_access.panel', true);
        $this->getJson('/api/admin/server/status')->assertOk();
        $this->getJson('/api/admin/server/metrics')->assertOk()->assertJsonMissingPath('names');
        $this->getJson('/api/admin/server/players')->assertForbidden();
        $this->getJson('/api/admin/server/plugins')->assertForbidden();
        $this->postJson('/api/admin/server/restart')->assertOk();
        $this->postJson('/api/admin/server/stop')->assertForbidden();
        $this->postJson('/api/admin/server/start')->assertForbidden();
        $this->postJson('/api/admin/server/command', ['command' => 'list'])->assertForbidden();
        $this->getJson('/api/admin/server/fm/tree')->assertForbidden();
        $this->getJson('/api/admin/server/console')->assertForbidden();

        $players = $this->role('Просмотр онлайна', ['server-status', 'server-players']);
        $this->assign($user, [$role, $players]);
        $this->actingAs($user)->getJson('/api/admin/server/metrics')->assertOk()->assertJsonPath('names.0', 'Example');
        $this->assertSame(2, DB::table('staff_role_users')->where('user_id', $user->id)->count());
    }
}
