<?php

namespace Tests\Feature;

use App\Domains\Moderation\Models\Punishment;
use App\Domains\Moderation\Services\PunishmentService;
use App\Domains\Users\Models\User;
use App\Domains\Users\Support\StaffAccess;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\TestCase;

final class HelperModerationTest extends TestCase
{
    use RefreshDatabase;

    private User $helper;

    protected function setUp(): void
    {
        parent::setUp();
        config(['services.discord.bot_key' => 'bot', 'services.minecraft.server_key' => 'game']);
        $this->helper = User::factory()->create(['role' => 'helper', 'discord_id' => '123456789012345678', 'minecraft_username' => 'Helper']);
    }

    private function issue(string $source, User $target, string $type = 'mute', ?string $key = null)
    {
        $path = $source === 'game' ? '/api/minecraft/punishments' : ($source === 'site' ? '/api/admin/punishments' : '/api/discord/punishments');

        return $this->postJson($path, [
            'actor_discord_id' => $this->helper->discord_id, 'actor_minecraft_username' => 'Helper',
            'type' => $type, 'target' => $target->username, 'reason' => 'Нарушение', 'duration_seconds' => null,
        ], ['X-Discord-Bot-Key' => 'bot', 'X-Minecraft-Server-Key' => 'game', 'Idempotency-Key' => $key ?? (string) Str::uuid()]);
    }

    public function test_mutes_from_all_origins_share_a_sliding_limit_and_denials_are_idempotent(): void
    {
        $this->freezeTime();
        $this->actingAs($this->helper);
        $targets = User::factory()->count(5)->create();
        $first = $this->issue('game', $targets[0])->assertCreated()->json('punishment.id');
        $this->travel(10)->minutes();
        $this->issue('game', $targets[1])->assertCreated();
        $this->issue('discord', $targets[2])->assertCreated();
        $key = (string) Str::uuid();
        $this->issue('site', $targets[3], key: $key)->assertStatus(429)
            ->assertHeader('Retry-After', '3000')->assertJsonPath('error.code', 'mute_limit');
        $this->issue('site', $targets[3], key: $key)->assertStatus(429)->assertHeader('Retry-After', '3000');
        $this->assertDatabaseCount('punishments', 3);
        $event = DB::table('discord_events')->where('type', 'punishment.limit_reached')->get();
        $this->assertCount(1, $event);
        $this->assertSame([
            'actor' => ['user_id' => $this->helper->id, 'username' => $this->helper->username, 'minecraft_username' => 'Helper', 'discord_id' => $this->helper->discord_id],
            'type' => 'mute', 'limit' => 3, 'window_seconds' => 3600,
            'target' => ['user_id' => $targets[3]->id, 'username' => $targets[3]->username], 'source' => 'site',
        ], json_decode($event[0]->payload, true));
        $this->postJson('/api/discord/punishments/'.$first.'/lift', [
            'actor_discord_id' => $this->helper->discord_id, 'reason' => 'Снят',
        ], ['X-Discord-Bot-Key' => 'bot', 'Idempotency-Key' => (string) Str::uuid()])->assertOk();
        $this->issue('discord', $targets[3])->assertStatus(429)->assertJsonPath('error.code', 'mute_limit');
        $this->travel(50)->minutes();
        $this->issue('game', $targets[4])->assertCreated();
        $this->assertDatabaseCount('punishments', 4);
    }

    public function test_helper_is_restricted_to_mutes_and_can_lift_a_moderator_mute(): void
    {
        $target = User::factory()->create();
        $mod = User::factory()->create(['role' => 'moderator']);
        $mute = Punishment::create(['target_id' => $target->id, 'issued_by_id' => $mod->id, 'type' => 'mute', 'source' => 'site', 'status' => 'active', 'reason' => 'Тест']);
        $headers = ['X-Discord-Bot-Key' => 'bot', 'Idempotency-Key' => (string) Str::uuid()];
        $this->postJson('/api/discord/punishments/'.$mute->id.'/lift', ['actor_discord_id' => $this->helper->discord_id, 'reason' => 'Снят'], $headers)->assertOk();

        foreach (['game', 'discord', 'site'] as $source) {
            $this->actingAs($this->helper);
            foreach (['ban', 'kick', 'rankban', 'ticketban'] as $type) {
                $this->issue($source, $target, $type)->assertForbidden();
            }
        }
        foreach (['ban', 'rankban', 'ticketban'] as $type) {
            $item = Punishment::create(['target_id' => $target->id, 'type' => $type, 'source' => 'site', 'status' => 'active', 'reason' => 'Тест']);
            $headers['Idempotency-Key'] = (string) Str::uuid();
            $this->postJson('/api/discord/punishments/'.$item->id.'/lift', ['actor_discord_id' => $this->helper->discord_id, 'reason' => 'Снят'], $headers)
                ->assertForbidden()->assertJsonPath('error.code', 'forbidden');
        }
        foreach (['/players/linked-accounts', '/staff/warns'] as $path) {
            $this->getJson('/api/discord'.$path.'?actor_discord_id='.$this->helper->discord_id.'&player='.$target->username.'&target='.$target->username, $headers)
                ->assertForbidden();
        }
        foreach (['/punishments/batch', '/punishments/lift-batch', '/staff/warns', '/staff/members'] as $path) {
            $headers['Idempotency-Key'] = (string) Str::uuid();
            $this->postJson('/api/discord'.$path, ['actor_discord_id' => $this->helper->discord_id, 'target' => $target->username, 'reason' => 'Тест'], $headers)
                ->assertForbidden();
        }
        $this->issue('discord', $this->helper)->assertForbidden();
        $admin = User::factory()->create(['role' => 'admin']);
        $this->issue('discord', $admin)->assertForbidden();
        $this->getJson('/api/admin/punishments')->assertOk();
    }

    public function test_expired_mutes_still_count_but_moderators_and_admins_have_no_role_limit(): void
    {
        $targets = User::factory()->count(5)->create();
        foreach (array_slice($targets->all(), 0, 3) as $target) {
            Punishment::create([
                'target_id' => $target->id, 'issued_by_id' => $this->helper->id, 'type' => 'mute',
                'status' => 'expired', 'source' => 'game', 'reason' => 'Истёк', 'created_at' => now()->subMinutes(5),
                'expires_at' => now()->subMinute(),
            ]);
        }
        $this->issue('discord', $targets[3])->assertStatus(429)->assertJsonPath('error.code', 'mute_limit');
        foreach (['moderator', 'admin'] as $role) {
            $actor = User::factory()->create(['role' => $role]);
            foreach ($targets as $target) {
                app(PunishmentService::class)->issue($actor, $target, 'site', [
                    'type' => 'mute', 'reason' => 'Тест без лимита', 'duration_seconds' => 60,
                ]);
            }
            $this->assertSame(5, Punishment::where('issued_by_id', $actor->id)->count());
            Punishment::where('issued_by_id', $actor->id)->update(['status' => 'lifted']);
        }
    }

    public function test_helper_handles_support_in_both_channels_and_loses_permissions_on_staff_removal(): void
    {
        $owner = User::factory()->create(['role' => 'admin', 'discord_id' => '223456789012345678']);
        config(['dot_inbox.owner_id' => $owner->id]);
        $this->assertTrue(StaffAccess::allows($this->helper, 'support'));
        $author = User::factory()->create();
        $ticket = $this->actingAs($author)->postJson('/api/support/tickets', ['subject' => 'Помощь с аккаунтом', 'body' => 'Нужна помощь со входом'])->assertCreated()->json('ticket.id');
        $this->actingAs($this->helper)->getJson('/api/admin/support')->assertOk();
        $this->postJson('/api/admin/support/'.$ticket.'/messages', ['body' => 'Помогу'])->assertOk()->assertJsonPath('ticket.messages.1.is_staff', true);
        $this->postJson('/api/admin/support/'.$ticket.'/close')->assertOk();
        $headers = ['X-Discord-Bot-Key' => 'bot', 'Idempotency-Key' => (string) Str::uuid()];
        $this->actingAs($author)->postJson('/api/support/tickets/'.$ticket.'/messages', ['body' => 'Ещё вопрос'])->assertOk();
        $this->postJson('/api/discord/tickets/'.$ticket.'/claim', ['actor_discord_id' => $this->helper->discord_id], $headers)->assertOk();
        $headers['Idempotency-Key'] = (string) Str::uuid();
        $this->postJson('/api/discord/tickets/'.$ticket.'/messages', ['actor_discord_id' => $this->helper->discord_id, 'text' => 'Ответ хелпера'], $headers)
            ->assertCreated()->assertJsonPath('message.author.is_staff', true);
        $headers['Idempotency-Key'] = (string) Str::uuid();
        $this->postJson('/api/discord/tickets/'.$ticket.'/close', ['actor_discord_id' => $this->helper->discord_id], $headers)->assertOk();
        $headers['Idempotency-Key'] = (string) Str::uuid();
        $this->postJson('/api/discord/staff/members', ['actor_discord_id' => $owner->discord_id, 'target' => $this->helper->username], $headers)->assertOk();
        $headers['Idempotency-Key'] = (string) Str::uuid();
        $this->postJson('/api/discord/staff/members/remove', ['actor_discord_id' => $owner->discord_id, 'target' => $this->helper->username, 'reason' => 'Снят'], $headers)->assertOk();
        $this->issue('discord', $author)->assertForbidden();
        $this->assertFalse(StaffAccess::allows($this->helper->fresh(), 'support'));
    }
}
