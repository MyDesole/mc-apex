<?php

namespace Tests\Feature;

use App\Domains\Moderation\Models\Punishment;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\TestCase;

final class PunishmentIntegrationTest extends TestCase
{
    use RefreshDatabase;

    private const MOD = '123456789012345678';

    private const ADMIN = '223456789012345678';

    private const PLAYER = '323456789012345678';

    private User $moderator;

    private User $admin;

    private User $target;

    protected function setUp(): void
    {
        parent::setUp();

        config(['services.discord.bot_key' => 'bot-fixture', 'services.minecraft.server_key' => 'game-fixture', 'services.discord.punishments_enabled' => true]);
        $this->moderator = User::factory()->create(['role' => 'moderator', 'discord_id' => self::MOD, 'minecraft_username' => 'GameMod']);
        $this->admin = User::factory()->create(['role' => 'admin', 'discord_id' => self::ADMIN]);
        $this->target = User::factory()->create(['discord_id' => self::PLAYER, 'minecraft_username' => 'GameTarget']);
    }

    public function test_ban_from_bot_updates_profile_and_queues_once_until_acknowledged(): void
    {
        $this->getJson('/api/discord/meta', $this->bot())->assertOk()->assertJsonFragment(['punish']);
        $this->getJson('/api/minecraft/commands')->assertForbidden();
        $key = (string) Str::uuid();
        $body = $this->issue('ban') + ['actor_discord_id' => self::MOD, 'duration_seconds' => 60];
        $issued = $this->postJson('/api/discord/punishments', $body, $this->bot($key))->assertCreated()
            ->assertJsonPath('punishment.target.discord_id', self::PLAYER)
            ->assertJsonPath('punishment.issued_by.discord_id', self::MOD)->json('punishment');
        $this->postJson('/api/discord/punishments', $body, $this->bot($key))->assertCreated()
            ->assertJsonPath('punishment.id', $issued['id']);

        $this->assertTrue($this->target->fresh()->isBanned());
        $this->assertSame(['punishment.issued', 'user.updated'], DB::table('discord_events')->orderBy('id')->pluck('type')->all());
        $this->assertDatabaseCount('minecraft_commands', 1);
        $command = $this->getJson('/api/minecraft/commands?types=punishment.apply', $this->game())->assertOk()
            ->assertJsonPath('commands.0.data.punishment.id', $issued['id'])->json('commands.0.id');
        $this->getJson('/api/minecraft/commands?after='.$command, $this->game())
            ->assertJsonPath('commands.0.id', $command);
        $this->postJson("/api/minecraft/commands/{$command}/result", ['ok' => true], $this->game())->assertOk();
        $this->postJson("/api/minecraft/commands/{$command}/result", ['ok' => false, 'details' => 'late'], $this->game())->assertOk();
        $this->getJson('/api/minecraft/commands', $this->game())->assertJsonCount(0, 'commands');
        $this->assertDatabaseCount('discord_events', 2);
    }

    public function test_ban_from_site_and_ban_from_game_share_history_with_no_game_echo(): void
    {
        $other = User::factory()->create(['minecraft_username' => 'OtherGame']);
        $site = $this->actingAs($this->moderator)->postJson('/api/admin/punishments', $this->issue('ban'), [
            'Idempotency-Key' => (string) Str::uuid(),
        ])->assertCreated()->assertJsonPath('punishment.source', 'site')->json('punishment.id');
        $this->postJson('/api/minecraft/punishments', [
            'actor_minecraft_username' => 'GameMod', 'type' => 'ban', 'target' => 'OtherGame', 'reason' => 'Тест игры',
        ], $this->game())->assertCreated()->assertJsonPath('punishment.source', 'game');
        $this->getJson('/api/minecraft/punishments/active?minecraft_username=OtherGame', $this->game())
            ->assertJsonPath('punishments.0.target.user_id', $other->id);
        $this->assertDatabaseCount('minecraft_commands', 1);
        $this->assertDatabaseHas('moderation_logs', ['target_user_id' => $other->id, 'action' => 'user.ban']);
        $this->assertSame(2, DB::table('discord_events')->where('type', 'punishment.issued')->count());

        $this->postJson("/api/minecraft/punishments/{$site}/lift", [
            'actor_minecraft_username' => 'CONSOLE', 'reason' => 'Проверено',
        ], $this->game())->assertOk()->assertJsonPath('punishment.lifted_by.username', 'Консоль');
        $this->assertDatabaseCount('minecraft_commands', 1);
        $this->assertFalse($this->target->fresh()->isBanned());
    }

    public function test_roles_unlinked_accounts_and_conflicts_are_checked(): void
    {
        $body = $this->issue('ban');
        $this->postJson('/api/discord/punishments', $body + ['actor_discord_id' => '423456789012345678'], $this->bot())
            ->assertForbidden()->assertJsonPath('error.code', 'not_linked');
        $this->postJson('/api/discord/punishments', $body + ['actor_discord_id' => self::PLAYER], $this->bot())
            ->assertForbidden()->assertJsonPath('error.code', 'forbidden');

        foreach ([$this->moderator, $this->admin] as $protected) {
            $this->postJson('/api/discord/punishments', ['target' => $protected->username] + $body + ['actor_discord_id' => self::MOD], $this->bot())
                ->assertForbidden()->assertJsonPath('error.code', 'forbidden');
        }

        $id = $this->postJson('/api/discord/punishments', $body + ['actor_discord_id' => self::MOD], $this->bot())
            ->assertCreated()->json('punishment.id');
        $this->postJson('/api/discord/punishments', $body + ['actor_discord_id' => self::MOD], $this->bot())->assertConflict();
        $this->postJson("/api/discord/punishments/{$id}/lift", [
            'actor_discord_id' => self::PLAYER, 'reason' => 'Нет допуска',
        ], $this->bot())->assertForbidden()->assertJsonPath('error.code', 'forbidden');
    }

    public function test_expiration_is_scheduled_and_ticketban_is_shared(): void
    {
        $this->freezeTime();
        $input = ['category' => 'other', 'subject' => 'Тест поддержки', 'text' => 'Текст обращения'];
        $this->postJson('/api/discord/punishments', $this->issue('ticketban') + [
            'actor_discord_id' => self::MOD, 'duration_seconds' => 30,
        ], $this->bot())->assertCreated();
        $this->postJson('/api/discord/tickets', $input + ['actor_discord_id' => self::PLAYER], $this->bot())
            ->assertForbidden()->assertJsonPath('error.code', 'ticket_banned');
        $this->actingAs($this->target)->postJson('/api/support/tickets', $input + ['body' => 'Текст обращения'])->assertForbidden();

        $this->postJson('/api/discord/punishments', $this->issue('kick') + ['actor_discord_id' => self::MOD], $this->bot())
            ->assertCreated()->assertJsonPath('punishment.status', 'expired');
        $this->travel(31)->seconds();
        $this->artisan('punishments:expire')->assertSuccessful();
        $this->artisan('punishments:expire')->assertSuccessful();
        $this->assertSame(1, DB::table('discord_events')->where('type', 'punishment.expired')->count());
        $this->assertDatabaseHas('punishments', ['type' => 'ticketban', 'status' => 'expired']);
        $this->postJson('/api/discord/tickets', $input + ['actor_discord_id' => self::PLAYER], $this->bot())->assertCreated();
    }

    public function test_batch_preview_and_real_lift_select_only_active_rows_by_issuer_and_date(): void
    {
        $this->postJson('/api/discord/punishments', $this->issue('mute') + ['actor_discord_id' => self::MOD], $this->bot())->assertCreated();
        $this->travel(2)->minutes();
        $this->postJson('/api/discord/punishments', $this->issue('rankban') + ['actor_discord_id' => self::MOD], $this->bot())->assertCreated();
        $this->postJson('/api/discord/punishments', $this->issue('ban') + ['actor_discord_id' => self::ADMIN], $this->bot())->assertCreated();

        $data = ['actor_discord_id' => self::ADMIN, 'issued_by' => 'GameMod', 'since' => now()->subMinute()->toIso8601String(), 'reason' => 'Исправлено'];
        $path = '/api/discord/punishments/lift-batch';
        $this->postJson($path, $data + ['dry_run' => true], $this->bot())->assertOk()
            ->assertJsonPath('count', 1)->assertJsonPath('punishments.0.type', 'rankban');
        $this->assertSame(3, Punishment::query()->active()->count());
        $key = (string) Str::uuid();
        $this->postJson($path, $data + ['dry_run' => false], $this->bot($key))->assertOk()->assertJsonPath('count', 1);
        $this->postJson($path, $data + ['dry_run' => false], $this->bot($key))->assertOk()->assertJsonPath('count', 1);
        $this->assertSame(2, Punishment::query()->active()->count());
        $this->assertSame(1, DB::table('discord_events')->where('type', 'punishment.lifted')->count());
    }

    public function test_linked_accounts_keep_addresses_private_and_batch_requires_selected_ids(): void
    {
        $other = User::factory()->create(['minecraft_username' => 'LinkedAccount']);
        foreach (['GameTarget', 'LinkedAccount'] as $name) {
            $this->postJson('/api/minecraft/logins', ['minecraft_username' => $name, 'ip' => '203.0.113.7'], $this->game())->assertOk();
        }
        $this->assertDatabaseMissing('minecraft_login_addresses', ['address_digest' => '203.0.113.7']);
        $path = '/api/discord/players/linked-accounts?player=GameTarget&actor_discord_id=';
        $this->getJson($path.self::PLAYER, $this->bot())->assertForbidden();
        $this->getJson($path.self::MOD, $this->bot())->assertOk()
            ->assertJsonPath('accounts.0.user_id', $other->id)->assertJsonPath('accounts.0.shared_addresses', 1)
            ->assertDontSee('203.0.113.7')->assertJsonMissingPath('accounts.0.address_digest');

        $this->postJson('/api/discord/punishments/batch', [
            'actor_discord_id' => self::MOD, 'type' => 'ban',
            'target_user_ids' => [$this->admin->id, $other->id], 'reason' => 'Выбрано персоналом',
        ], $this->bot())->assertOk()->assertJsonPath('skipped.0.code', 'forbidden')->assertJsonCount(1, 'punishments');
        $this->assertFalse($this->target->fresh()->isBanned());
    }

    public function test_staff_warnings_require_admin_and_third_warning_is_emitted_once(): void
    {
        $path = '/api/discord/staff/warns';
        $body = ['target' => 'GameMod', 'reason' => 'Проверка действий'];
        $this->postJson($path, $body + ['actor_discord_id' => self::MOD], $this->bot())->assertForbidden();
        $this->postJson($path, ['target' => 'GameTarget'] + $body + ['actor_discord_id' => self::ADMIN], $this->bot())
            ->assertBadRequest()->assertJsonPath('error.code', 'validation');
        for ($count = 1; $count <= 3; $count++) {
            $key = (string) Str::uuid();
            $response = $this->postJson($path, $body + ['actor_discord_id' => self::ADMIN], $this->bot($key));
            $response->assertCreated()->assertJsonPath('active_count', $count);
        }
        $repeat = $this->postJson($path, $body + ['actor_discord_id' => self::ADMIN], $this->bot($key))
            ->assertCreated()->assertJsonPath('active_count', 3);
        $warnings = $this->getJson('/api/discord/events', $this->bot())->assertOk()
            ->assertJsonCount(3, 'events')->assertJsonPath('events.2.type', 'staff.warned');
        $warnings->assertJsonPath('events.2.data.active_count', 3);

        $this->postJson($path.'/'.$repeat->json('warn.id').'/revoke', [
            'actor_discord_id' => self::ADMIN, 'reason' => 'Отозвано',
        ], $this->bot())->assertOk()->assertJsonPath('active_count', 2);
    }

    private function issue(string $type): array
    {
        return ['target' => 'GameTarget', 'type' => $type, 'reason' => 'Проверка контракта'];
    }

    private function bot(?string $key = null): array
    {
        return ['X-Discord-Bot-Key' => 'bot-fixture', 'Idempotency-Key' => $key ?? (string) Str::uuid()];
    }

    private function game(): array
    {
        return ['X-Minecraft-Server-Key' => 'game-fixture', 'Idempotency-Key' => (string) Str::uuid()];
    }
}
