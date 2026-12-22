<?php

namespace Tests\Feature;

use App\Domains\Core\Services\LaunchAnnouncements;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class LaunchAnnouncementsTest extends TestCase
{
    use RefreshDatabase;

    protected function setUp(): void
    {
        parent::setUp();
        $this->travelTo(now()->setDate(2026, 12, 10));
        config(['winter.enabled' => true, 'winter.announcement.enabled' => true]);
    }

    public function test_guest_cannot_read_or_acknowledge_announcements(): void
    {
        $this->getJson('/api/launch-announcements')->assertUnauthorized();
        $this->postJson('/api/launch-announcements/acknowledge', ['kind' => 'feed'])->assertUnauthorized();
        $this->assertDatabaseCount('user_launch_announcements', 0);
    }

    public function test_feed_first_then_winter_only_on_next_login_without_reload_advancement(): void
    {
        $user = User::factory()->create();
        $launch = app(LaunchAnnouncements::class);
        $this->assertSame('feed', $launch->current($user, 'first-login')['kind']);
        $this->assertSame('feed', $launch->current($user, 'first-login')['kind']);
        $this->assertSame(1, DB::table('user_launch_announcements')->value('login_counter'));
        $launch->acknowledge($user, 'first-login', 'feed');
        $this->assertNull($launch->current($user, 'first-login'));
        $launch->acknowledge($user, 'first-login', 'feed');
        $this->assertNull($launch->current($user, 'first-login'));
        $this->assertSame('winter', $launch->current($user, 'second-login')['kind']);
        $this->assertSame('winter', $launch->current($user, 'second-login')['kind']);
        $launch->acknowledge($user, 'second-login', 'winter');
        $this->assertNull($launch->current($user, 'second-login'));
        $this->assertNull($launch->current($user, 'third-login'));
        $this->assertNotNull(DB::table('winter_launch_impressions')->where('user_id', $user->id)->value('dismissed_at'));
    }

    public function test_existing_other_sessions_cannot_skip_wait_for_a_new_login(): void
    {
        $user = User::factory()->create();
        $launch = app(LaunchAnnouncements::class);
        $launch->registerLogin($user, 'browser-a');
        $launch->registerLogin($user, 'browser-b');
        $launch->acknowledge($user, 'browser-a', 'feed');
        $this->assertNull($launch->current($user, 'browser-a'));
        $this->assertNull($launch->current($user, 'browser-b'));
        $this->assertSame('winter', $launch->current($user, 'browser-b-new-login')['kind']);
    }

    public function test_pending_feed_is_not_skipped_after_another_login_or_legacy_winter_receipt(): void
    {
        $user = User::factory()->create();
        DB::table('winter_launch_impressions')->insert(['user_id' => $user->id, 'campaign' => config('winter.announcement.id'), 'shown_at' => now(), 'dismissed_at' => now()]);
        $launch = app(LaunchAnnouncements::class);
        $launch->registerLogin($user, 'first');
        $this->assertSame('feed', $launch->current($user, 'second')['kind']);
        $launch->acknowledge($user, 'second', 'feed');
        $this->assertNull($launch->current($user, 'second'));
        $this->assertSame('winter', $launch->current($user, 'third')['kind']);
    }

    public function test_endpoint_does_not_allow_early_winter_acknowledgement_and_accounts_are_isolated(): void
    {
        $one = User::factory()->create();
        $two = User::factory()->create();
        $this->actingAs($one)->getJson('/api/launch-announcements')->assertOk()->assertJsonPath('announcement.kind', 'feed');
        $this->postJson('/api/launch-announcements/acknowledge', ['kind' => 'winter'])->assertUnprocessable();
        $this->postJson('/api/launch-announcements/acknowledge', ['kind' => 'feed'])->assertOk();
        $this->getJson('/api/launch-announcements')->assertJsonPath('announcement', null);
        $this->actingAs($two)->getJson('/api/launch-announcements')->assertJsonPath('announcement.kind', 'feed');
    }

    public function test_feed_announcement_works_when_winter_is_disabled_or_over(): void
    {
        config(['winter.enabled' => false]);
        $user = User::factory()->create();
        $launch = app(LaunchAnnouncements::class);
        $this->assertSame('feed', $launch->current($user, 'one')['kind']);
        $launch->acknowledge($user, 'one', 'feed');
        $this->assertNull($launch->current($user, 'two'));
    }
}
