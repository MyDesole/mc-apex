<?php

namespace Tests\Feature;

use App\Domains\Discord\Services\DiscordEvents;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\TestCase;

final class DiscordCustomRolesTest extends TestCase
{
    use RefreshDatabase;

    private User $admin;

    private User $player;

    protected function setUp(): void
    {
        parent::setUp();
        $this->admin = User::factory()->create(['role' => 'admin', 'discord_id' => '123456789012345678']);
        $this->player = User::factory()->create(['discord_id' => '223456789012345678']);
        config(['dot_inbox.owner_id' => $this->admin->id, 'services.discord.bot_key' => 'bot']);
    }

    private function role(string $name): int
    {
        return $this->actingAs($this->admin)->postJson('/api/admin/staff-roles', [
            'name' => $name, 'permissions' => ['support'],
        ])->assertCreated()->json('id');
    }

    private function assign(array $ids): void
    {
        $this->actingAs($this->admin)->putJson('/api/admin/staff-roles/users/'.$this->player->id, [
            'role_ids' => $ids, 'roles_only' => false,
        ])->assertOk();
    }

    private function botGet(string $path)
    {
        return $this->getJson('/api/discord'.$path, ['X-Discord-Bot-Key' => 'bot']);
    }

    private function staff(string $action, ?string $key = null)
    {
        return $this->postJson('/api/discord/staff/members'.$action, [
            'actor_discord_id' => $this->admin->discord_id, 'target' => $this->player->username, 'reason' => 'Снят',
        ], ['X-Discord-Bot-Key' => 'bot', 'Idempotency-Key' => $key ?? (string) Str::uuid()]);
    }

    public function test_custom_roles_are_public_names_in_all_discord_payloads_and_prior_roles_survive_staff_removal(): void
    {
        $this->botGet('/users/'.$this->player->discord_id)->assertJsonPath('user.custom_roles', []);
        $this->botGet('/players/lookup?q='.$this->player->username)->assertJsonPath('player.custom_roles', []);
        $z = $this->role('Я — куратор');
        $a = $this->role('Администратор сервера');
        $this->assign([$z, $a]);
        $expected = [['id' => $a, 'name' => 'Администратор сервера'], ['id' => $z, 'name' => 'Я — куратор']];
        $this->botGet('/users/'.$this->player->discord_id)->assertJsonPath('user.custom_roles', $expected);
        $this->botGet('/users?after_id='.$this->admin->id)->assertJsonPath('users.0.user.custom_roles', $expected);
        $this->botGet('/players/lookup?q='.$this->player->username)->assertJsonPath('player.custom_roles', $expected);
        app(DiscordEvents::class)->user('user.linked', $this->player->fresh());
        $this->assertSame($expected, json_decode(DB::table('discord_events')->where('type', 'user.linked')->value('payload'), true)['user']['custom_roles']);
        $this->staff('')->assertOk()->assertJsonPath('member.custom_roles', $expected);
        $this->botGet('/staff/members')->assertJsonPath('members.0.custom_roles', $expected);
        $added = json_decode(DB::table('discord_events')->where('type', 'staff.added')->value('payload'), true);
        $this->assertSame($expected, $added['member']['custom_roles']);
        $key = (string) Str::uuid();
        $this->staff('/remove', $key)->assertOk()->assertJsonPath('member.custom_roles', $expected);
        $this->staff('/remove', $key)->assertOk()->assertJsonPath('member.custom_roles', $expected);
        $removed = DB::table('discord_events')->where('type', 'staff.removed')->get();
        $this->assertCount(1, $removed);
        $this->assertSame($expected, json_decode($removed[0]->payload, true)['member']['custom_roles']);
        $updated = json_decode(DB::table('discord_events')->where('type', 'user.updated')->orderByDesc('id')->value('payload'), true);
        $this->assertSame([], $updated['user']['custom_roles']);
        $this->botGet('/users/'.$this->player->discord_id)->assertJsonPath('user.custom_roles', []);
    }

    public function test_assignment_removal_rename_and_deletion_publish_updated_snapshots_for_linked_accounts(): void
    {
        $id = $this->role('Куратор');
        $this->assign([$id]);
        $events = DB::table('discord_events')->where('type', 'user.updated')->get();
        $this->assertCount(1, $events);
        $this->assertSame([['id' => $id, 'name' => 'Куратор']], json_decode($events[0]->payload, true)['user']['custom_roles']);
        $this->assign([$id]);
        $this->assertDatabaseCount('discord_events', 1);

        $second = User::factory()->create(['discord_id' => '323456789012345678']);
        $unlinked = User::factory()->create();
        DB::table('staff_role_users')->insert([
            ['staff_role_id' => $id, 'user_id' => $second->id],
            ['staff_role_id' => $id, 'user_id' => $unlinked->id],
        ]);
        $cursor = DB::table('discord_events')->max('id');
        $this->actingAs($this->admin)->putJson('/api/admin/staff-roles/'.$id, [
            'name' => 'Медиа куратор', 'permissions' => ['support'],
        ])->assertOk();
        $renamed = DB::table('discord_events')->where('id', '>', $cursor)->get();
        $this->assertCount(2, $renamed);
        foreach ($renamed as $event) {
            $this->assertSame('user.updated', $event->type);
            $payload = json_decode($event->payload, true);
            $this->assertSame([['id' => $id, 'name' => 'Медиа куратор']], $payload['user']['custom_roles']);
            $this->assertArrayNotHasKey('permissions', $payload['user']['custom_roles'][0]);
        }
        $this->assign([]);
        $updated = json_decode(DB::table('discord_events')->orderByDesc('id')->value('payload'), true);
        $this->assertSame([], $updated['user']['custom_roles']);
        $cursor = DB::table('discord_events')->max('id');
        $this->actingAs($this->admin)->deleteJson('/api/admin/staff-roles/'.$id)->assertOk();
        $deleted = DB::table('discord_events')->where('id', '>', $cursor)->get();
        $this->assertCount(1, $deleted);
        $this->assertSame($second->id, json_decode($deleted[0]->payload, true)['user']['id']);
        $this->assertSame([], json_decode($deleted[0]->payload, true)['user']['custom_roles']);
    }

    public function test_custom_role_events_roll_back_with_the_assignment(): void
    {
        $id = $this->role('Проверяющий');
        DB::beginTransaction();
        $this->assign([$id]);
        $this->assertDatabaseCount('discord_events', 1);
        DB::rollBack();
        $this->assertDatabaseCount('discord_events', 0);
        $this->assertDatabaseCount('staff_role_users', 0);
    }
}
