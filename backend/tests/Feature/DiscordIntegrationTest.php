<?php

namespace Tests\Feature;

use App\Domains\Bridge\Models\BridgeRank;
use App\Domains\Discord\Services\DiscordEvents;
use App\Domains\Minecraft\Services\ModPlayerService;
use App\Domains\Moderation\Models\ModerationLog;
use App\Domains\Tiers\Models\TierTest;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Illuminate\Testing\TestResponse;
use Tests\Feature\Concerns\ClanFixtures;
use Tests\TestCase;

final class DiscordIntegrationTest extends TestCase
{
    use ClanFixtures;
    use RefreshDatabase;

    private const KEY = 'test-only-discord-bot-key';

    private const FIRST_ID = '12345678901234567890';

    private const SECOND_ID = '22345678901234567890';

    protected function setUp(): void
    {
        parent::setUp();
        config(['services.discord.bot_key' => self::KEY, 'app.frontend_url' => 'https://mc-apex.ru']);
    }

    public function test_bot_key_fails_closed_and_meta_lists_only_implemented_features(): void
    {
        $this->getJson('/api/discord/meta')->assertForbidden()->assertJsonPath('error.code', 'forbidden');
        $this->getJson('/api/discord/meta', ['X-Discord-Bot-Key' => 'wrong'])
            ->assertForbidden()->assertJsonPath('error.code', 'forbidden');
        $this->botGet('/meta')->assertExactJson(['contract' => 1, 'features' => ['link', 'profile', 'tickets', 'staff', 'screenshare', 'stats']]);

        config(['services.discord.bot_key' => '']);
        $this->botGet('/meta')->assertForbidden()->assertJsonPath('error.code', 'forbidden');
    }

    public function test_unknown_user_and_profile_have_success_responses(): void
    {
        $this->botGet('/users/'.self::FIRST_ID)->assertOk()->assertExactJson(['linked' => false]);
        $this->botGet('/players/lookup?discord_id='.self::FIRST_ID)->assertOk()->assertExactJson(['found' => false]);
        $this->botGet('/players/lookup')->assertBadRequest()->assertJsonPath('error.code', 'validation');
    }

    public function test_code_links_current_website_account_and_emits_role_and_nickname_changes(): void
    {
        $user = User::factory()->create(['minecraft_username' => 'Bridger_1']);
        $this->getJson('/api/settings/discord')->assertUnauthorized();
        $code = $this->issue(self::FIRST_ID)->assertOk()->assertJsonPath('url', 'https://mc-apex.ru/settings/discord')->json('code');
        $this->actingAs($user, 'web')->postJson('/api/settings/discord/link', ['code' => strtolower($code)])->assertOk();
        $this->actingAs($user->refresh(), 'web')->getJson('/api/settings/discord')
            ->assertJsonPath('discord_username', 'discord-player');
        $this->assertDatabaseHas('users', ['id' => $user->id, 'discord_id' => self::FIRST_ID]);

        $admin = User::factory()->create(['role' => 'admin']);
        $this->actingAs($admin, 'web')->postJson("/api/admin/users/{$user->id}/role", ['role' => 'screensharer'])->assertOk();
        $user->refresh()->update(['minecraft_username' => 'Bridger_2']);
        $events = $this->botGet('/events?after=0&limit=2')->assertOk()
            ->assertJsonPath('events.0.type', 'user.linked')
            ->assertJsonPath('events.0.data.discord_id', self::FIRST_ID)
            ->assertJsonPath('events.1.type', 'user.updated')
            ->assertJsonPath('events.1.data.user.role', 'screensharer');
        $next = $this->botGet('/events?after='.$events->json('last_id'))->assertOk()
            ->assertJsonCount(1, 'events')->assertJsonPath('events.0.data.user.minecraft_username', 'Bridger_2');
        $this->botGet('/events?after='.$next->json('last_id'))->assertExactJson(['events' => [], 'last_id' => $next->json('last_id')]);
    }

    public function test_code_is_single_use_replacing_it_invalidates_the_old_one_and_expiry_is_enforced(): void
    {
        $one = User::factory()->create();
        $two = User::factory()->create();
        $first = $this->issue(self::FIRST_ID)->assertOk()->json('code');
        $second = $this->issue(self::FIRST_ID)->assertOk()->json('code');
        $this->actingAs($one, 'web')->postJson('/api/settings/discord/link', ['code' => $first])->assertBadRequest();
        $this->postJson('/api/settings/discord/link', ['code' => $second])->assertOk();
        $this->actingAs($two, 'web')->postJson('/api/settings/discord/link', ['code' => $second])->assertBadRequest();
        $this->issue(self::FIRST_ID)->assertConflict()->assertJsonPath('error.code', 'conflict');

        $expires = $this->issue(self::SECOND_ID)->assertOk()->json('code');
        $this->travel(11)->minutes();
        $this->postJson('/api/settings/discord/link', ['code' => $expires])->assertBadRequest();
    }

    public function test_bot_mutations_replay_the_same_response_and_reject_a_key_used_for_other_input(): void
    {
        $user = User::factory()->create();
        $key = (string) Str::uuid();
        $issue = $this->issue(self::FIRST_ID, $key)->assertOk();
        $this->issue(self::FIRST_ID, $key)->assertExactJson($issue->json());
        $this->issue(self::SECOND_ID, $key)->assertConflict();

        $this->actingAs($user, 'web')->postJson('/api/settings/discord/link', ['code' => $issue->json('code')])->assertOk();
        $unlinkKey = (string) Str::uuid();
        $this->unlink(self::FIRST_ID, self::FIRST_ID, $unlinkKey)->assertOk()->assertExactJson(['ok' => true]);
        $this->unlink(self::FIRST_ID, self::FIRST_ID, $unlinkKey)->assertOk()->assertExactJson(['ok' => true]);
        $this->unlink(self::FIRST_ID, self::FIRST_ID)->assertForbidden()->assertJsonPath('error.code', 'not_linked');
        $this->assertDatabaseCount('discord_events', 2);
        $this->botGet('/events')->assertJsonPath('events.1.type', 'user.unlinked')
            ->assertJsonPath('events.1.data.discord_id', self::FIRST_ID)->assertJsonPath('events.1.data.user_id', $user->id);
        $this->postJson('/api/discord/link/codes', ['discord_id' => self::FIRST_ID], $this->headers())
            ->assertBadRequest()->assertJsonPath('error.code', 'validation');
    }

    public function test_only_owner_or_eligible_admin_can_unlink_and_admin_action_is_audited(): void
    {
        $user = User::factory()->create(['discord_id' => self::FIRST_ID]);
        $actor = User::factory()->create(['discord_id' => self::SECOND_ID]);
        $this->unlink(self::FIRST_ID, self::SECOND_ID)->assertForbidden()->assertJsonPath('error.code', 'forbidden');
        $actor->update(['role' => 'admin', 'is_banned' => true]);
        $this->unlink(self::FIRST_ID, self::SECOND_ID)->assertForbidden()->assertJsonPath('error.code', 'actor_banned');

        $actor->update(['is_banned' => false]);
        $this->unlink(self::FIRST_ID, self::SECOND_ID)->assertOk();
        $this->assertDatabaseHas('moderation_logs', [
            'actor_id' => $actor->id, 'target_user_id' => $user->id, 'action' => 'user.discord_unlinked',
        ]);
        $log = ModerationLog::where('action', 'user.discord_unlinked')->firstOrFail();
        $this->assertSame('discord', $log->details['source']);
    }

    public function test_relink_to_a_different_discord_has_a_seven_day_cooldown_that_an_admin_can_reset(): void
    {
        $user = User::factory()->create(['discord_id' => self::FIRST_ID]);
        $admin = User::factory()->create(['role' => 'admin']);
        $this->actingAs($user, 'web')->deleteJson('/api/settings/discord/link')->assertOk();
        $code = $this->issue(self::SECOND_ID)->assertOk()->json('code');
        $this->postJson('/api/settings/discord/link', ['code' => $code])->assertConflict();
        $url = "/api/admin/users/{$user->id}/discord/relink-cooldown";
        $this->deleteJson($url)->assertForbidden();
        $this->actingAs($admin, 'web')->deleteJson($url)->assertOk();
        $this->actingAs($user, 'web')->postJson('/api/settings/discord/link', ['code' => $code])->assertOk();
    }

    public function test_list_and_lookup_preserve_string_ids_and_do_not_disclose_profile_secrets(): void
    {
        $one = User::factory()->create(['discord_id' => self::FIRST_ID, 'minecraft_username' => 'Minecraft_1']);
        $two = User::factory()->create(['discord_id' => self::SECOND_ID, 'profile_visibility' => 'private']);
        $this->botGet('/users?limit=1')->assertJsonPath('users.0.discord_id', self::FIRST_ID)
            ->assertJsonPath('next_after_id', $one->id)->assertJsonMissingPath('users.0.user.email');
        $this->botGet('/users?after_id='.$one->id)->assertJsonPath('users.0.discord_id', self::SECOND_ID)
            ->assertJsonPath('next_after_id', null);
        $this->botGet('/players/lookup?q=minecraft_1')->assertOk()
            ->assertJsonPath('player.discord_id', self::FIRST_ID)->assertJsonMissingPath('player.email')
            ->assertJsonMissingPath('player.password')->assertJsonMissingPath('player.ip');
        $this->botGet('/players/lookup?discord_id='.self::SECOND_ID)->assertExactJson([
            'found' => true, 'visible' => false, 'player' => ['username' => $two->username],
        ]);
    }

    public function test_event_cleanup_keeps_at_least_seven_days_and_cursor_remains_monotonic(): void
    {
        $user = User::factory()->create(['discord_id' => self::FIRST_ID]);
        $user->update(['role' => 'tester']);
        $first = $this->botGet('/events')->assertJsonCount(1, 'events')->json('last_id');
        $this->travel(6)->days();
        app(DiscordEvents::class)->prune();
        $this->botGet('/events')->assertJsonCount(1, 'events');
        $this->travel(2)->days();
        app(DiscordEvents::class)->prune();
        $this->botGet('/events?after='.$first)->assertExactJson(['events' => [], 'last_id' => $first]);
        $user->update(['role' => 'user']);
        $this->assertGreaterThan($first, $this->botGet('/events?after='.$first)->json('last_id'));
    }

    public function test_events_capture_clan_tier_rank_and_ban_changes_and_roll_back_with_the_change(): void
    {
        $user = User::factory()->create(['discord_id' => self::FIRST_ID]);
        $clan = $this->clan();
        $rank = BridgeRank::create(['key' => 'discord-test', 'label' => 'Мастер', 'color' => '#8b5cf6']);

        $member = $this->member($clan, $user);
        $user->update(['tier' => 'A', 'tier_score' => 80]);
        $user->update(['bridge_rank_id' => $rank->id]);
        $user->update(['is_banned' => true, 'banned_until' => now()->addDay()]);
        $member->delete();

        DB::beginTransaction();
        $user->update(['username' => 'RolledBack']);
        DB::rollBack();

        $this->botGet('/events')->assertOk()->assertJsonCount(5, 'events')
            ->assertJsonPath('events.0.data.user.clan.tag', $clan->tag)
            ->assertJsonPath('events.1.data.user.tier', 'A')
            ->assertJsonPath('events.2.data.user.bridge_rank.label', 'Мастер')
            ->assertJsonPath('events.3.data.user.banned', true)
            ->assertJsonPath('events.4.data.user.clan', null);
    }

    public function test_finishing_a_tier_test_updates_the_linked_discord_role_and_profile_rank(): void
    {
        $player = User::factory()->create(['rating_points' => 80]);
        User::factory()->create(['rating_points' => 100]);
        $tester = User::factory()->tester()->create();

        $code = $this->issue(self::FIRST_ID)->assertOk()->json('code');
        $this->actingAs($player, 'web')->postJson('/api/settings/discord/link', ['code' => $code])->assertOk();
        $cursor = $this->botGet('/events')->assertJsonPath('events.0.type', 'user.linked')
            ->assertJsonPath('events.0.data.user.tier', null)->json('last_id');

        $test = TierTest::create([
            'user_id' => $player->id, 'mode' => 'pvp', 'contact_type' => 'discord',
            'contact_value' => 'player', 'preferred_time' => 'Сегодня', 'status' => 'pending',
        ]);
        $path = '/api/tester/tier-tests/'.$test->id;
        $this->actingAs($tester)->postJson($path.'/claim')->assertOk();
        $this->postJson($path.'/complete', [
            'block_placing' => 16, 'rotka' => 16, 'movement' => 16, 'aim' => 16, 'game_sense' => 16,
        ])->assertOk();

        $tier = $player->fresh()->publicTier();
        $this->assertNotNull($tier);
        $this->botGet('/events?after='.$cursor)->assertJsonCount(2, 'events')
            ->assertJsonPath('events.0.type', 'user.updated')
            ->assertJsonPath('events.0.data.user.aspects.0.tier', $tier)
            ->assertJsonPath('events.1.type', 'user.updated')
            ->assertJsonPath('events.1.data.discord_id', self::FIRST_ID)
            ->assertJsonPath('events.1.data.user.tier', $tier)
            ->assertJsonPath('events.1.data.user.tier_color', ModPlayerService::TIER_COLORS[$tier]);
        $this->botGet('/players/lookup?discord_id='.self::FIRST_ID)->assertJsonPath('player.rank_position', 2);
    }

    public function test_mode_tier_changes_reach_discord_even_when_the_overall_tier_is_unchanged(): void
    {
        $player = User::factory()->create(['tier' => 'A', 'tier_score' => 80]);
        $player->aspectPvp()->create([
            'block_placing' => 16, 'rotka' => 16, 'movement' => 16, 'aim' => 16, 'game_sense' => 16,
        ]);
        $player->aspectBedwars()->create([
            'pvp' => 9, 'game_sense' => 9, 'bed_play' => 9, 'teamplay' => 9, 'building' => 9,
        ]);
        $code = $this->issue(self::FIRST_ID)->assertOk()->json('code');
        $this->actingAs($player, 'web')->postJson('/api/settings/discord/link', ['code' => $code])->assertOk();
        $before = [
            ['mode' => 'pvp', 'tier' => 'A', 'score' => 80],
            ['mode' => 'bedwars', 'tier' => 'C', 'score' => 45],
        ];
        $cursor = $this->botGet('/events')->assertJsonPath('events.0.type', 'user.linked')
            ->assertJsonPath('events.0.data.user.aspects', $before)->json('last_id');

        $admin = User::factory()->create(['role' => 'admin']);
        $this->actingAs($admin, 'web')->putJson('/api/admin/users/'.$player->id.'/aspects', [
            'mode' => 'bedwars', 'block_placing' => 12, 'game_sense' => 12, 'rotka' => 12, 'movement' => 12, 'aim' => 12,
        ])->assertOk();

        $after = [$before[0], ['mode' => 'bedwars', 'tier' => 'B', 'score' => 60]];
        $this->botGet('/events?after='.$cursor)->assertJsonCount(1, 'events')
            ->assertJsonPath('events.0.type', 'user.updated')->assertJsonPath('events.0.data.user.tier', 'A')
            ->assertJsonPath('events.0.data.user.aspects', $after);
        $this->botGet('/users/'.self::FIRST_ID)->assertJsonPath('user.aspects', $after);
        $this->botGet('/users')->assertJsonPath('users.0.user.aspects', $after);
        $this->botGet('/players/lookup?discord_id='.self::FIRST_ID)->assertJsonPath('player.aspects', $after);
    }

    private function botGet(string $path): TestResponse
    {
        return $this->getJson('/api/discord'.$path, $this->headers());
    }

    private function issue(string $discordId, ?string $key = null): TestResponse
    {
        return $this->postJson('/api/discord/link/codes', [
            'discord_id' => $discordId, 'discord_username' => 'discord-player',
        ], $this->headers($key ?? (string) Str::uuid()));
    }

    private function unlink(string $discordId, string $actor, ?string $key = null): TestResponse
    {
        return $this->deleteJson('/api/discord/users/'.$discordId.'/link', ['actor_discord_id' => $actor], $this->headers($key ?? (string) Str::uuid()));
    }

    private function headers(?string $key = null): array
    {
        return ['X-Discord-Bot-Key' => self::KEY] + ($key === null ? [] : ['Idempotency-Key' => $key]);
    }
}
