<?php

namespace Tests\Feature;

use App\Domains\Users\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class FrontierLaunchTest extends TestCase
{
    use RefreshDatabase;

    protected function tearDown(): void
    {
        CarbonImmutable::setTestNow();
        parent::tearDown();
    }

    public function test_launch_impression_is_once_per_account_only_during_opening_day_in_moscow(): void
    {
        config(['frontier.enabled' => true, 'frontier.start_date' => '2026-12-07']);
        $route = '/api/frontier/launch-impression';
        $first = User::factory()->create();
        $second = User::factory()->create();
        $this->postJson($route)->assertUnauthorized();

        CarbonImmutable::setTestNow('2026-12-06T20:59:59Z');
        $this->getJson('/api/site')
            ->assertJsonPath('frontier_launch.starts_at', '2026-12-07T00:00:00+03:00')
            ->assertJsonPath('frontier_launch.ends_at', '2026-12-08T00:00:00+03:00');
        $this->actingAs($first)->postJson($route)->assertOk()->assertJsonPath('show', false);
        $this->assertDatabaseCount('frontier_launch_impressions', 0);

        CarbonImmutable::setTestNow('2026-12-06T21:00:00Z');
        $this->actingAs($first)->postJson($route)->assertOk()->assertJsonPath('show', true);
        $this->actingAs($first)->postJson($route)->assertOk()->assertJsonPath('show', false);
        $this->actingAs($second)->postJson($route)->assertOk()->assertJsonPath('show', true);
        $this->assertDatabaseCount('frontier_launch_impressions', 2);

        CarbonImmutable::setTestNow('2026-12-07T21:00:00Z');
        $late = User::factory()->create();
        $this->actingAs($late)->postJson($route)->assertOk()->assertJsonPath('show', false);
        $this->assertDatabaseCount('frontier_launch_impressions', 2);
    }
}
