<?php

namespace Tests\Feature;

use App\Domains\Games\Frontier\FrontierCampaign;
use App\Domains\Users\Models\User;
use Illuminate\Console\Scheduling\Schedule;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class FrontierDisabledTest extends TestCase
{
    use RefreshDatabase;

    public function test_all_entry_points_are_closed_for_guests_and_players(): void
    {
        config(['frontier.enabled' => false]);
        $this->getJson('/api/frontier')->assertNotFound();
        $this->postJson('/api/frontier')->assertNotFound();
        $this->postJson('/api/frontier/launch-impression')->assertNotFound();

        $this->actingAs(User::factory()->create());
        $this->getJson('/api/frontier')->assertNotFound();
        $this->postJson('/api/frontier', ['action' => 'sponsor'])->assertNotFound();
        $this->postJson('/api/frontier/launch-impression')->assertNotFound();
        $this->getJson('/api/site')->assertOk()->assertJsonMissingPath('frontier_launch');
        $this->assertDatabaseCount('frontier_launch_impressions', 0);
    }

    public function test_campaign_cannot_advance_or_award_prizes_even_if_called_directly(): void
    {
        config(['frontier.enabled' => false]);
        DB::enableQueryLog();
        DB::flushQueryLog();
        $this->assertSame([], app(FrontierCampaign::class)->run());
        $this->assertSame([], DB::getQueryLog());
        DB::disableQueryLog();

        $event = collect(app(Schedule::class)->events())->first(fn ($event) => $event->description === 'frontier:resolve');
        $this->assertNotNull($event);
        $this->assertFalse($event->filtersPass($this->app));
    }
}
