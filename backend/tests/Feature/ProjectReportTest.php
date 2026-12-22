<?php

namespace Tests\Feature;

use App\Domains\Tiers\Models\TierTest;
use App\Domains\Users\Models\User;
use App\Http\Middleware\TouchLastSeen;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Http\Request;
use Illuminate\Support\Carbon;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

final class ProjectReportTest extends TestCase
{
    use RefreshDatabase;

    public function test_report_distinguishes_periods_and_visibility_and_exports_pdf(): void
    {
        $this->travelTo(Carbon::parse('2026-12-03 14:30:01', 'UTC'));
        $owner = User::factory()->create(['created_at' => '2026-08-01']);
        $tester = User::factory()->create(['created_at' => '2026-10-01']);
        $player = User::factory()->create(['created_at' => '2026-11-26 21:00:00']);
        $earlier = User::factory()->create(['created_at' => '2026-11-26 20:59:59']);
        config(['dot_inbox.owner_id' => $owner->id]);

        DB::table('site_activity_days')->insert([
            ['day' => '2026-12-01', 'user_id' => $player->id],
            ['day' => '2026-12-02', 'user_id' => $player->id],
            ['day' => '2026-12-02', 'user_id' => $earlier->id],
        ]);
        DB::table('coin_transactions')->insert([
            ['user_id' => $player->id, 'amount' => 101, 'source' => 'daily_bonus', 'created_at' => '2026-12-01 08:00:00'],
            ['user_id' => $player->id, 'amount' => -60, 'source' => 'purchase', 'created_at' => '2026-12-02 08:00:00'],
            ['user_id' => $earlier->id, 'amount' => 500, 'source' => 'admin', 'created_at' => '2026-11-25 08:00:00'],
        ]);

        $test = TierTest::create([
            'user_id' => $player->id, 'tester_id' => $tester->id,
            'mode' => 'pvp', 'status' => 'completed', 'completed_at' => '2026-12-02 14:05:00',
            'claimed_at' => '2026-12-02 13:15:00', 'result_tier' => 'A', 'result_score' => 90,
            'contact_value' => 'private-contact', 'servers' => ['ApexPvP'],
        ]);
        $test->created_at = '2026-12-02 13:00:00';
        $test->save();

        $manual = TierTest::create([
            'user_id' => $player->id, 'tester_id' => $tester->id,
            'mode' => 'bedwars', 'status' => 'completed', 'completed_at' => '2026-12-01 14:05:00',
        ]);
        DB::table('tier_test_events')->insert([
            'tier_test_id' => $manual->id, 'actor_id' => $tester->id, 'actor_name' => $tester->username, 'action' => 'conducted_manually', 'created_at' => '2026-12-01 14:05:00',
        ]);

        $this->getJson('/api/admin/project-analytics')->assertUnauthorized();
        $this->actingAs($tester)->getJson('/api/admin/project-analytics')->assertForbidden();
        $this->getJson('/api/admin/project-analytics/pdf')->assertForbidden();

        $report = $this->actingAs($owner)->getJson('/api/admin/project-analytics?period=week')->assertOk()
            ->assertJsonPath('period.from', '2026-11-27')
            ->assertJsonPath('audience.registrations', 1)
            ->assertJsonPath('audience.tracked_visitors', 2)
            ->assertJsonPath('tests.completed', 2)
            ->assertJsonPath('tests.average_wait_minutes', 15)
            ->assertJsonPath('tests.register.0.tester', $tester->username)
            ->assertJsonPath('tests.register.0.method', 'queue')
            ->assertJsonPath('tests.register.1.method', 'manual')
            ->assertJsonPath('economy.credits', 101)
            ->assertJsonPath('economy.debits', 60)
            ->assertJsonPath('economy.net', 41)
            ->assertJsonPath('series.0.active', null)
            ->assertJsonPath('series.0.registrations', 1)
            ->assertDontSee('private-contact');
        $this->assertCount(7, $report->json('series'));
        $this->getJson('/api/admin/project-analytics?period=month')->assertJsonPath('economy.credits', 601);
        $this->getJson('/api/admin/project-analytics?period=half-year')->assertJsonPath('period.interval', 'week');
        $this->getJson('/api/admin/project-analytics?period=all')->assertJsonPath('period.from', '2026-08-01');
        $this->getJson('/api/admin/project-analytics?period=invalid')->assertUnprocessable();
        $pdf = $this->get('/api/admin/project-analytics/pdf?period=week')->assertOk()
            ->assertHeader('Content-Type', 'application/pdf')
            ->assertHeader('Content-Disposition', 'attachment; filename="apex-report-week-2026-12-03.pdf"');
        $this->assertStringStartsWith('%PDF-', $pdf->getContent());

        $file = getenv('PROJECT_REPORT_FIXTURE');
        if ($file) {
            file_put_contents($file, $pdf->getContent());
        }
    }

    public function test_authenticated_site_presence_is_deduplicated_and_crosses_moscow_midnight(): void
    {
        $this->travelTo(Carbon::parse('2026-12-02 20:59:55', 'UTC'));
        $user = User::factory()->create();
        $request = Request::create('/api/auth/me');
        $request->setLaravelSession(app('session')->driver());
        $request->setUserResolver(fn () => $user);
        $middleware = new TouchLastSeen();
        $next = fn () => response()->noContent();

        $middleware->handle($request, $next);
        $middleware->handle($request, $next);
        $this->travel(6)->seconds();
        $middleware->handle($request, $next);

        $this->assertDatabaseCount('site_activity_days', 2);
        $this->assertDatabaseHas('site_activity_days', ['day' => '2026-12-02', 'user_id' => $user->id]);
        $this->assertDatabaseHas('site_activity_days', ['day' => '2026-12-03', 'user_id' => $user->id]);
    }
}
