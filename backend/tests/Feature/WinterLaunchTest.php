<?php

namespace Tests\Feature;

use App\Domains\Users\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class WinterLaunchTest extends TestCase
{
    use RefreshDatabase;

    protected function setUp(): void
    {
        parent::setUp();
        config(['winter.enabled' => true]);
        CarbonImmutable::setTestNow('2026-12-10 12:00:00+03:00');
    }

    protected function tearDown(): void
    {
        CarbonImmutable::setTestNow();
        parent::tearDown();
    }

    public function test_announcement_repeats_until_explicit_dismissal_then_stays_dismissed(): void
    {
        $this->getJson('/api/site')->assertOk()
            ->assertJsonPath('winter_announcement.first_prize_rubles', 1000)
            ->assertJsonPath('winter_announcement.ends_at', '2027-01-08T00:00:00+03:00');
        $this->postJson('/api/winter/launch-impression')->assertUnauthorized();
        $first = User::factory()->create();
        $second = User::factory()->create();
        $this->actingAs($first)->postJson('/api/winter/launch-impression')->assertOk()->assertJsonPath('show', true);
        $this->actingAs($first)->postJson('/api/winter/launch-impression')->assertOk()->assertJsonPath('show', true);
        $this->actingAs($first)->postJson('/api/winter/launch-dismiss', ['campaign' => config('winter.announcement.id')])->assertOk()->assertJsonPath('dismissed', true);
        $this->actingAs($first)->postJson('/api/winter/launch-impression')->assertOk()->assertJsonPath('show', false);
        $this->actingAs($second)->postJson('/api/winter/launch-impression')->assertOk()->assertJsonPath('show', true);
        $this->assertDatabaseCount('winter_launch_impressions', 2);
    }

    public function test_disabled_or_finished_event_does_not_advertise_or_record_a_show(): void
    {
        $this->actingAs(User::factory()->create());
        config(['winter.enabled' => false]);
        $this->getJson('/api/site')->assertOk()->assertJsonMissingPath('winter_announcement');
        $this->postJson('/api/winter/launch-impression')->assertNotFound();
        config(['winter.enabled' => true, 'winter.announcement.enabled' => false]);
        $this->getJson('/api/site')->assertOk()->assertJsonMissingPath('winter_announcement');
        $this->postJson('/api/winter/launch-impression')->assertNotFound();
        config(['winter.announcement.enabled' => true]);
        CarbonImmutable::setTestNow('2027-01-08 00:00:00+03:00');
        $this->getJson('/api/site')->assertOk()->assertJsonMissingPath('winter_announcement');
        $this->postJson('/api/winter/launch-impression')->assertNotFound();
        $this->assertDatabaseCount('winter_launch_impressions', 0);
    }

    public function test_before_start_no_show_is_consumed_and_campaign_ids_are_independent(): void
    {
        $this->actingAs(User::factory()->create());
        CarbonImmutable::setTestNow('2026-12-05 23:59:59+03:00');
        $this->postJson('/api/winter/launch-impression')->assertOk()->assertJsonPath('show', false);
        $this->assertDatabaseCount('winter_launch_impressions', 0);
        CarbonImmutable::setTestNow('2026-12-06 00:00:00+03:00');
        $this->postJson('/api/winter/launch-impression')->assertOk()->assertJsonPath('show', true);
        config(['winter.announcement.id' => 'next-campaign']);
        $this->postJson('/api/winter/launch-impression')->assertOk()->assertJsonPath('show', true);
        $this->assertDatabaseCount('winter_launch_impressions', 2);
    }

    public function test_old_display_receipts_do_not_hide_an_unread_announcement(): void
    {
        $user = User::factory()->create();
        DB::table('winter_launch_impressions')->insert([
            'user_id' => $user->id, 'campaign' => config('winter.announcement.id'), 'shown_at' => now(),
        ]);
        $this->actingAs($user)->postJson('/api/winter/launch-impression')->assertOk()->assertJsonPath('show', true);
        $this->actingAs($user)->postJson('/api/winter/launch-impression')->assertOk()->assertJsonPath('show', true);
        $this->assertDatabaseMissing('winter_launch_impressions', ['user_id' => $user->id, 'dismissed_at' => now()]);
        $this->postJson('/api/winter/launch-dismiss', ['campaign' => 'unknown'])->assertUnprocessable();
        $this->postJson('/api/winter/launch-dismiss', ['campaign' => config('winter.announcement.id')])->assertOk();
        $this->postJson('/api/winter/launch-dismiss', ['campaign' => config('winter.announcement.id')])->assertOk();
        $this->postJson('/api/winter/launch-impression')->assertOk()->assertJsonPath('show', false);
        $this->assertDatabaseCount('winter_launch_impressions', 1);
    }
}
