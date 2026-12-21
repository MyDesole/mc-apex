<?php

namespace Tests\Feature;

use App\Domains\Moderation\Models\ModerationLog;
use App\Domains\Users\Models\User;
use App\Domains\Users\Support\StaffAccess;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Illuminate\Testing\TestResponse;
use Tests\TestCase;

final class DiscordStaffTest extends TestCase
{
    use RefreshDatabase;

    private const KEY = 'test-only-discord-bot-key';

    private const ADMIN_ID = '123456789012345678';

    private const TARGET_ID = '223456789012345678';

    protected function setUp(): void
    {
        parent::setUp();

        config(['services.discord.bot_key' => self::KEY, 'app.frontend_url' => 'https://mc-apex.ru']);
    }

    public function test_membership_is_present_in_discord_profiles_and_the_site_profile(): void
    {
        $admin = User::factory()->create(['role' => 'admin', 'discord_id' => self::ADMIN_ID]);
        $target = User::factory()->create(['discord_id' => self::TARGET_ID, 'minecraft_username' => 'HelperOne']);

        $this->botGet('/meta')->assertOk()->assertJsonFragment(['staff']);
        $this->botGet('/users/'.self::TARGET_ID)->assertJsonPath('user.staff', false);
        $this->botPost('', ['actor_discord_id' => self::ADMIN_ID, 'target' => 'helperone'])
            ->assertOk()->assertJsonPath('member.user_id', $target->id)
            ->assertJsonPath('member.added_by.user_id', $admin->id);

        $this->botGet('/users/'.self::TARGET_ID)->assertJsonPath('user.staff', true)->assertJsonPath('user.role', 'user');
        $this->botGet('/users?after_id='.$admin->id)->assertJsonPath('users.0.user.staff', true);
        $this->botGet('/players/lookup?discord_id='.self::TARGET_ID)->assertJsonPath('player.staff', true);
        $this->getJson('/api/players/'.$target->id)->assertOk()->assertJsonPath('user.staff', true);
    }

    public function test_bot_grant_and_removal_are_audited_and_idempotent(): void
    {
        $admin = User::factory()->create(['role' => 'admin', 'discord_id' => self::ADMIN_ID]);
        $target = User::factory()->tester()->create(['discord_id' => self::TARGET_ID]);
        DB::table('staff_permissions')->insert(['user_id' => $target->id, 'permission' => 'support']);
        $roleId = DB::table('staff_roles')->insertGetId(['name' => 'Support team']);
        DB::table('staff_role_users')->insert(['user_id' => $target->id, 'staff_role_id' => $roleId]);
        DB::table('staff_role_permissions')->insert(['staff_role_id' => $roleId, 'permission' => 'tier-conduct']);

        $payload = ['actor_discord_id' => self::ADMIN_ID, 'target_discord_id' => self::TARGET_ID];
        $grantKey = (string) Str::uuid();
        $granted = $this->botPost('', $payload, $grantKey)->assertOk();
        $this->botPost('', $payload, $grantKey)->assertExactJson($granted->json());
        $this->botPost('', $payload)->assertConflict()->assertJsonPath('error.code', 'conflict');

        $removeKey = (string) Str::uuid();
        $removal = $payload + ['reason' => 'Неактивность'];
        $this->botPost('/remove', $payload)->assertBadRequest()->assertJsonPath('error.code', 'validation');
        $removed = $this->botPost('/remove', $removal, $removeKey)->assertOk()
            ->assertJsonPath('member.role', 'user')->assertJsonPath('previous_role', 'tester')
            ->assertJsonPath('member.discord_id', self::TARGET_ID);
        $this->botPost('/remove', $removal, $removeKey)->assertExactJson($removed->json());
        $this->botPost('/remove', $removal)->assertConflict()->assertJsonPath('error.code', 'conflict');

        $this->assertDatabaseHas('users', ['id' => $target->id, 'role' => 'user', 'staff_since' => null, 'staff_added_by' => null]);
        $this->assertDatabaseMissing('staff_permissions', ['user_id' => $target->id]);
        $this->assertDatabaseMissing('staff_role_users', ['user_id' => $target->id]);
        $this->assertSame(['discord', 'discord'], ModerationLog::where('target_user_id', $target->id)->orderBy('id')->get()->pluck('details.source')->all());

        $this->botGet('/events')->assertOk()->assertJsonCount(4, 'events')
            ->assertJsonPath('events.0.type', 'user.updated')
            ->assertJsonPath('events.0.data.user.staff', true)
            ->assertJsonPath('events.1.type', 'staff.added')
            ->assertJsonPath('events.1.data.member.added_by.discord_id', $admin->discord_id)
            ->assertJsonPath('events.2.type', 'user.updated')
            ->assertJsonPath('events.2.data.user.staff', false)
            ->assertJsonPath('events.2.data.user.role', 'user')
            ->assertJsonPath('events.3.type', 'staff.removed')
            ->assertJsonPath('events.3.data.member.discord_id', self::TARGET_ID)
            ->assertJsonPath('events.3.data.removed_by.user_id', $admin->id)
            ->assertJsonPath('events.3.data.previous_role', 'tester')
            ->assertJsonPath('events.3.data.reason', 'Неактивность');
    }

    public function test_bot_rejects_non_admins_unlinked_actors_and_protected_targets(): void
    {
        $admin = User::factory()->create(['role' => 'admin', 'discord_id' => self::ADMIN_ID]);
        $target = User::factory()->create(['role' => 'admin', 'discord_id' => self::TARGET_ID]);
        $moderator = User::factory()->create(['role' => 'moderator', 'discord_id' => '323456789012345678']);
        $player = User::factory()->create(['discord_id' => '423456789012345678']);
        $banned = User::factory()->create(['is_banned' => true]);
        $this->getJson('/api/discord/staff/members')->assertForbidden();

        foreach (['', '/remove'] as $path) {
            foreach ([$moderator->discord_id, $player->discord_id] as $actorId) {
                $this->botPost($path, ['actor_discord_id' => $actorId, 'target' => $target->username, 'reason' => 'Тест'])
                    ->assertForbidden()->assertJsonPath('error.code', 'forbidden');
            }
            $this->botPost($path, ['actor_discord_id' => '523456789012345678', 'target' => $target->username, 'reason' => 'Тест'])
                ->assertForbidden()->assertJsonPath('error.code', 'not_linked');
        }

        $this->botPost('', ['actor_discord_id' => self::ADMIN_ID, 'target' => $banned->username])
            ->assertConflict()->assertJsonPath('error.code', 'conflict');
        $this->botPost('', ['actor_discord_id' => self::ADMIN_ID, 'target' => 'MissingPlayer'])
            ->assertNotFound()->assertJsonPath('error.code', 'not_found');

        foreach ([$admin, $target] as $protected) {
            $data = ['actor_discord_id' => self::ADMIN_ID, 'target_discord_id' => $protected->discord_id];
            $this->botPost('', $data)->assertOk();
            $this->botPost('/remove', $data + ['reason' => 'Тест'])->assertForbidden()->assertJsonPath('error.code', 'forbidden');
        }
    }

    public function test_panel_uses_the_same_events_and_members_are_listed_by_join_date(): void
    {
        $admin = User::factory()->create(['role' => 'admin', 'discord_id' => self::ADMIN_ID]);
        $owner = User::factory()->create();
        config(['dot_inbox.owner_id' => $owner->id]);
        DB::table('staff_permissions')->insert(['user_id' => $admin->id, 'permission' => 'user-roles']);
        $linked = User::factory()->create(['discord_id' => self::TARGET_ID]);
        $unlinked = User::factory()->create();
        $moderator = User::factory()->create(['role' => 'moderator']);
        DB::table('staff_permissions')->insert(['user_id' => $moderator->id, 'permission' => 'user-roles']);
        $this->assertTrue(StaffAccess::allows($moderator, 'user-roles'));

        $this->actingAs($moderator)->postJson('/api/admin/users/'.$linked->id.'/staff')->assertForbidden();
        $this->actingAs($admin)->postJson('/api/admin/users/'.$unlinked->id.'/staff')->assertOk();
        $this->travel(1)->seconds();
        $this->postJson('/api/admin/users/'.$linked->id.'/staff')->assertOk();
        $this->botGet('/staff/members')->assertOk()
            ->assertJsonPath('members.0.user_id', $unlinked->id)
            ->assertJsonPath('members.0.discord_id', null)
            ->assertJsonPath('members.1.user_id', $linked->id);

        $this->postJson('/api/admin/users/'.$linked->id.'/staff/remove', ['reason' => 'По заявлению'])->assertOk();
        $this->botGet('/events')->assertOk()->assertJsonCount(5, 'events')
            ->assertJsonPath('events.0.type', 'staff.added')
            ->assertJsonPath('events.0.data.member.discord_id', null)
            ->assertJsonPath('events.1.type', 'user.updated')
            ->assertJsonPath('events.1.data.user.staff', true)
            ->assertJsonPath('events.2.type', 'staff.added')
            ->assertJsonPath('events.3.type', 'user.updated')
            ->assertJsonPath('events.3.data.user.staff', false)
            ->assertJsonPath('events.4.type', 'staff.removed')
            ->assertJsonPath('events.4.data.reason', 'По заявлению');

        $this->assertSame(['site', 'site'], ModerationLog::where('target_user_id', $linked->id)->orderBy('id')->get()->pluck('details.source')->all());
    }

    private function botGet(string $path): TestResponse
    {
        return $this->getJson('/api/discord'.$path, ['X-Discord-Bot-Key' => self::KEY]);
    }

    private function botPost(string $path, array $data, ?string $key = null): TestResponse
    {
        return $this->postJson('/api/discord/staff/members'.$path, $data, [
            'X-Discord-Bot-Key' => self::KEY, 'Idempotency-Key' => $key ?? (string) Str::uuid(),
        ]);
    }
}
