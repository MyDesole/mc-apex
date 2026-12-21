<?php

namespace Tests\Feature;

use App\Domains\Moderation\Models\ScreenshareCheck;
use App\Domains\Moderation\Services\ScreenshareService;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\TestCase;

final class ScreenshareIntegrationTest extends TestCase
{
    use RefreshDatabase;

    private User $checker;

    private User $suspect;

    private User $requester;

    protected function setUp(): void
    {
        parent::setUp();
        config(['services.discord.bot_key' => 'bot', 'services.minecraft.server_key' => 'game']);
        $this->checker = User::factory()->create(['role' => 'screensharer', 'discord_id' => '123456789012345678', 'minecraft_username' => 'Checker']);
        $this->suspect = User::factory()->create(['minecraft_username' => 'Suspect']);
        $this->requester = User::factory()->create(['minecraft_username' => 'Requester']);
    }

    private function game(string $path, array $body, ?string $key = null)
    {
        return $this->postJson('/api/minecraft/screenshares'.$path, $body, ['X-Minecraft-Server-Key' => 'game', 'Idempotency-Key' => $key ?? (string) Str::uuid()]);
    }

    private function bot(string $path, array $body = [], ?string $key = null)
    {
        return $this->postJson('/api/discord/screenshares'.$path, ['actor_discord_id' => $this->checker->discord_id] + $body,
            ['X-Discord-Bot-Key' => 'bot', 'Idempotency-Key' => $key ?? (string) Str::uuid()]);
    }

    private function requestCheck(?string $key = null): int
    {
        return $this->game('', ['requested_by' => 'Requester', 'suspect' => 'Suspect', 'reason' => 'Подозрительная игра'], $key)
            ->assertOk()->assertJsonPath('check.status', 'requested')->json('check.id');
    }

    public function test_discord_workflow_emits_commands_and_retains_messages_for_only_one_day(): void
    {
        $this->freezeTime();
        $this->getJson('/api/discord/meta', ['X-Discord-Bot-Key' => 'bot'])->assertJsonFragment(['screenshare']);
        $key = (string) Str::uuid();
        $id = $this->requestCheck($key);
        $this->assertSame($id, $this->requestCheck($key));
        $this->assertDatabaseCount('screenshare_checks', 1);
        $this->assertDatabaseCount('discord_events', 1);
        $this->getJson('/api/minecraft/screenshares?status=open', ['X-Minecraft-Server-Key' => 'game'])->assertJsonPath('checks.0.id', $id);
        $this->getJson('/api/discord/screenshares?status=open', ['X-Discord-Bot-Key' => 'bot'])->assertJsonPath('checks.0.id', $id);

        $claimKey = (string) Str::uuid();
        $this->bot('/'.$id.'/claim', key: $claimKey)->assertOk()->assertJsonPath('check.claimed_via', 'discord')->assertJsonPath('check.expires_at', null);
        $this->bot('/'.$id.'/claim', key: $claimKey)->assertOk();
        $this->bot('/'.$id.'/claim')->assertConflict();
        $this->assertDatabaseCount('minecraft_commands', 1);
        foreach (['waiting_match' => ['frozen', false], 'frozen' => ['frozen', true], 'suspect_left' => ['suspect_online', false],
            'suspect_returned' => ['suspect_online', true], 'code_received' => ['code_received', true]] as $change => [$field, $expected]) {
            $key = (string) Str::uuid();
            $this->game('/'.$id.'/status', ['change' => $change], $key)->assertOk()->assertJsonPath('check.'.$field, $expected);
            $this->game('/'.$id.'/status', ['change' => $change], $key)->assertOk();
        }
        $secret = 'AnyDesk-test-password';
        $key = (string) Str::uuid();
        $message = $this->bot('/'.$id.'/messages', ['text' => $secret, 'discord_message_id' => '323456789012345678'], $key)->assertOk()->json('message.id');
        $this->bot('/'.$id.'/messages', ['text' => $secret, 'discord_message_id' => '323456789012345678'], $key)->assertOk()->assertJsonPath('message.id', $message);
        $this->bot('/'.$id.'/messages', ['text' => $secret, 'discord_message_id' => '323456789012345678'])->assertOk()->assertJsonPath('message.id', $message);
        $before = DB::table('minecraft_commands')->count();
        $key = (string) Str::uuid();
        $this->game('/'.$id.'/messages', ['from' => 'suspect', 'text' => '123 456 789'], $key)->assertOk();
        $this->game('/'.$id.'/messages', ['from' => 'suspect', 'text' => '123 456 789'], $key)->assertOk();
        $this->assertSame($before, DB::table('minecraft_commands')->count());
        $this->assertDatabaseCount('screenshare_messages', 2);
        $this->assertStringNotContainsString($secret, DB::table('screenshare_messages')->value('text'));
        $this->actingAs($this->checker)->getJson('/api/admin/screenshares/'.$id)->assertOk()->assertJsonCount(2, 'messages');
        $this->bot('/'.$id.'/result', ['result' => 'cheats'])->assertBadRequest();
        $this->bot('/'.$id.'/result', ['result' => 'refuse', 'comment' => ' '])->assertBadRequest();
        $key = (string) Str::uuid();
        $this->bot('/'.$id.'/result', ['result' => 'clean'], $key)->assertOk()->assertJsonPath('check.status', 'finished');
        $this->bot('/'.$id.'/result', ['result' => 'clean'], $key)->assertOk();
        $this->assertSame(['screenshare.start', 'screenshare.message', 'screenshare.finish'], DB::table('minecraft_commands')->orderBy('id')->pluck('type')->all());
        $this->travel(23)->hours();
        app(ScreenshareService::class)->purge();
        $this->assertDatabaseCount('screenshare_messages', 2);
        $this->travel(1)->hours();
        app(ScreenshareService::class)->purge();
        $this->assertDatabaseCount('screenshare_messages', 0);
        $this->assertDatabaseCount('screenshare_checks', 1);
        $this->assertFalse(DB::table('discord_events')->where('type', 'screenshare.message')->exists());
        $this->assertFalse(DB::table('minecraft_commands')->where('type', 'screenshare.message')->exists());
        $this->assertFalse(DB::table('discord_idempotency')->where('screenshare_check_id', $id)->exists());
    }

    public function test_game_can_take_over_a_check_without_echoing_commands_and_game_chat_is_not_stored(): void
    {
        $id = $this->requestCheck();
        $this->bot('/'.$id.'/claim')->assertOk();
        $other = User::factory()->create(['role' => 'screensharer', 'minecraft_username' => 'OtherChecker']);
        $key = (string) Str::uuid();
        $this->game('/'.$id.'/claim', ['actor_minecraft_username' => 'OtherChecker'], $key)->assertOk()
            ->assertJsonPath('check.claimed_via', 'game')->assertJsonPath('check.checker.user_id', $other->id);
        $this->game('/'.$id.'/claim', ['actor_minecraft_username' => 'OtherChecker'], $key)->assertOk();
        $this->game('/'.$id.'/messages', ['from' => 'suspect', 'text' => 'local game chat'])->assertConflict();
        $this->assertDatabaseCount('screenshare_messages', 0);
        $this->game('/'.$id.'/result', ['actor_minecraft_username' => 'OtherChecker', 'result' => 'clean'])->assertOk();
        $this->assertDatabaseCount('minecraft_commands', 1);
    }

    public function test_claims_permissions_and_protected_suspects_are_enforced(): void
    {
        $id = $this->requestCheck();
        $this->requester->forceFill(['role' => 'moderator', 'discord_id' => '223456789012345678'])->save();
        $denied = ['actor_discord_id' => $this->requester->discord_id];
        $this->postJson('/api/discord/screenshares/'.$id.'/claim', $denied, ['X-Discord-Bot-Key' => 'bot', 'Idempotency-Key' => (string) Str::uuid()])->assertForbidden();
        $this->requester->update(['role' => 'user']);
        $this->postJson('/api/discord/screenshares/'.$id.'/claim', $denied, ['X-Discord-Bot-Key' => 'bot', 'Idempotency-Key' => (string) Str::uuid()])->assertForbidden();
        $this->bot('/'.$id.'/claim')->assertOk();
        $other = User::factory()->create(['role' => 'screensharer', 'discord_id' => '423456789012345678']);
        foreach (['messages' => ['text' => 'test'], 'release' => [], 'result' => ['result' => 'clean']] as $action => $body) {
            $this->postJson('/api/discord/screenshares/'.$id.'/'.$action, ['actor_discord_id' => $other->discord_id] + $body,
                ['X-Discord-Bot-Key' => 'bot', 'Idempotency-Key' => (string) Str::uuid()])->assertForbidden();
        }
        $this->actingAs($other)->getJson('/api/admin/screenshares/'.$id)->assertForbidden();
        $this->actingAs($this->requester)->getJson('/api/admin/screenshares/'.$id)->assertForbidden();
        $this->game('', ['requested_by' => 'Requester', 'suspect' => 'Suspect', 'reason' => 'duplicate'])->assertConflict();
        $next = User::factory()->create(['minecraft_username' => 'NextSuspect']);
        $nextId = $this->game('', ['requested_by' => 'Requester', 'suspect' => 'NextSuspect', 'reason' => 'test'])->assertOk()->json('check.id');
        $this->bot('/'.$nextId.'/claim')->assertConflict();
        $admin = User::factory()->create(['role' => 'admin', 'minecraft_username' => 'Protected']);
        $this->game('', ['requested_by' => 'Requester', 'suspect' => 'Protected', 'reason' => 'test'])->assertForbidden();
        $this->game('/direct', ['actor_minecraft_username' => 'Checker', 'suspect' => 'Checker', 'reason' => 'self'])->assertForbidden();
    }

    public function test_admin_can_finish_another_check_and_invalid_linked_bans_roll_back(): void
    {
        $id = $this->requestCheck();
        $this->bot('/'.$id.'/claim')->assertOk();
        $admin = User::factory()->create(['role' => 'admin', 'discord_id' => '623456789012345678']);
        $this->actingAs($admin)->getJson('/api/admin/screenshares/'.$id)->assertOk();
        $this->postJson('/api/discord/screenshares/'.$id.'/result', [
            'actor_discord_id' => $admin->discord_id, 'result' => 'cheats', 'comment' => 'Подтверждено',
        ], ['X-Discord-Bot-Key' => 'bot', 'Idempotency-Key' => (string) Str::uuid()])->assertOk();
        $wrongTarget = User::factory()->create();
        $this->postJson('/api/discord/punishments', [
            'actor_discord_id' => $admin->discord_id, 'type' => 'ban', 'target' => $wrongTarget->username,
            'reason' => 'Проверка', 'screenshare_id' => $id,
        ], ['X-Discord-Bot-Key' => 'bot', 'Idempotency-Key' => (string) Str::uuid()])->assertConflict();
        $this->assertDatabaseCount('punishments', 0);
        $this->assertFalse($wrongTarget->fresh()->isBanned());
    }

    public function test_release_restarts_expiry_and_direct_calls_and_bans_follow_the_contract(): void
    {
        $this->freezeTime();
        $id = $this->requestCheck();
        $this->bot('/'.$id.'/claim')->assertOk();
        $this->game('/'.$id.'/status', ['change' => 'frozen'])->assertOk();
        $this->travel(10)->minutes();
        $key = (string) Str::uuid();
        $this->bot('/'.$id.'/release', key: $key)->assertOk()->assertJsonPath('check.status', 'requested')
            ->assertJsonPath('check.checker', null)->assertJsonPath('check.frozen', true);
        $this->bot('/'.$id.'/release', key: $key)->assertOk();
        $this->travel(14)->minutes();
        app(ScreenshareService::class)->expire();
        $this->assertSame('requested', ScreenshareCheck::find($id)->status);
        $this->travel(1)->minutes();
        app(ScreenshareService::class)->expire();
        $this->assertSame('expired', ScreenshareCheck::find($id)->status);
        $this->bot('/'.$id.'/claim')->assertConflict();
        $this->assertSame(['screenshare.start', 'screenshare.release', 'screenshare.expire'], DB::table('minecraft_commands')->orderBy('id')->pluck('type')->all());

        $id = $this->game('/direct', ['actor_minecraft_username' => 'Checker', 'suspect' => 'Suspect', 'reason' => 'direct'])->assertOk()
            ->assertJsonPath('check.requested_by', null)->assertJsonPath('check.claimed_via', 'game')->json('check.id');
        $this->game('/'.$id.'/result', ['actor_minecraft_username' => 'Checker', 'result' => 'cheats', 'comment' => 'Подтверждено'])->assertOk();
        $body = ['type' => 'ban', 'target' => $this->suspect->username, 'reason' => 'Читы', 'screenshare_id' => $id];
        $this->postJson('/api/discord/punishments', $body + ['actor_discord_id' => $this->checker->discord_id],
            ['X-Discord-Bot-Key' => 'bot', 'Idempotency-Key' => (string) Str::uuid()])->assertForbidden();
        $moderator = User::factory()->create(['role' => 'moderator', 'discord_id' => '523456789012345678']);
        $ban = $this->postJson('/api/discord/punishments', $body + ['actor_discord_id' => $moderator->discord_id],
            ['X-Discord-Bot-Key' => 'bot', 'Idempotency-Key' => (string) Str::uuid()])->assertCreated()->json('punishment.id');
        $this->assertSame($ban, ScreenshareCheck::find($id)->punishment_id);
    }
}
