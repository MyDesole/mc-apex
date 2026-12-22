<?php

namespace Tests\Feature;

use App\Domains\Tiers\Models\TierTest;
use App\Domains\Tiers\Models\TierTestFeedback;
use App\Domains\Tiers\Services\TierTestService;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Notification;
use Tests\TestCase;

class TierTestFeedbackTest extends TestCase
{
    use RefreshDatabase;

    private function completed(array $overrides = []): array
    {
        $player = User::factory()->create(['role' => 'user']);
        $tester = User::factory()->create(['role' => 'tester']);
        $test = TierTest::create(array_merge([
            'user_id' => $player->id, 'tester_id' => $tester->id,
            'mode' => 'pvp', 'status' => 'completed', 'result_tier' => 'B', 'completed_at' => now(),
        ], $overrides));

        return [$player, $tester, $test];
    }

    public function test_completion_opens_prompt_and_reload_does_not_consume_it(): void
    {
        [$player, , $test] = $this->completed(['status' => 'in_progress']);
        $this->actingAs($player)->getJson('/api/tier-tests/feedback/pending')->assertOk()->assertJsonPath('tier_test', null);
        $test->update(['status' => 'completed']);
        for ($i = 0; $i < 2; $i++) {
            $this->getJson('/api/tier-tests/feedback/pending')->assertOk()
                ->assertJsonPath('tier_test.id', $test->id)->assertJsonPath('tier_test.tester.id', $test->tester_id);
        }
        $this->assertNotNull($test->fresh()->feedback_available_at);
    }

    public function test_manual_conduct_also_opens_prompt(): void
    {
        Notification::fake();
        [$player, $tester] = $this->completed();
        $test = app(TierTestService::class)->conductManually($player, $tester, 'bedwars', [
            'pvp' => 80, 'game_sense' => 80, 'bed_play' => 80, 'teamplay' => 80, 'building' => 80,
        ]);
        $this->assertNotNull($test->feedback_available_at);
    }

    public function test_preexisting_tests_and_self_tests_do_not_open_prompt(): void
    {
        [$player, , $test] = $this->completed();
        DB::table('tier_tests')->where('id', $test->id)->update(['feedback_available_at' => null]);
        TierTest::create(['user_id' => $player->id, 'tester_id' => $player->id, 'mode' => 'pvp', 'status' => 'completed']);
        TierTest::create(['user_id' => $player->id, 'mode' => 'pvp', 'status' => 'cancelled']);
        $this->actingAs($player)->getJson('/api/tier-tests/feedback/pending')->assertJsonPath('tier_test', null);
    }

    public function test_only_owner_can_review_or_dismiss_a_completed_test(): void
    {
        [$player, $tester, $test] = $this->completed();
        $url = '/api/tier-tests/'.$test->id.'/feedback';
        $this->getJson('/api/tier-tests/feedback/pending')->assertUnauthorized();
        $this->postJson($url, ['rating' => 5])->assertUnauthorized();
        $this->actingAs($tester)->postJson($url, ['rating' => 5])->assertForbidden();
        $this->postJson($url.'/dismiss')->assertForbidden();
        $this->getJson('/api/tier-tests/feedback/pending')->assertJsonPath('tier_test', null);
        $this->actingAs($player)->postJson($url, ['rating' => 4, 'comment' => '  Хорошо объяснил  '])->assertCreated()
            ->assertJsonPath('feedback.tester_id', $tester->id)->assertJsonPath('feedback.comment', 'Хорошо объяснил');
        $this->getJson('/api/tier-tests/feedback/pending')->assertJsonPath('tier_test', null);
        $this->assertDatabaseHas('tier_test_feedback', ['tier_test_id' => $test->id, 'user_id' => $player->id, 'rating' => 4]);
    }

    public function test_review_is_idempotent_and_does_not_overwrite_first_rating(): void
    {
        [$player, , $test] = $this->completed();
        $url = '/api/tier-tests/'.$test->id.'/feedback';
        $this->actingAs($player)->postJson($url, ['rating' => 2])->assertCreated()->assertJsonPath('feedback.comment', null);
        $this->postJson($url, ['rating' => 5, 'comment' => 'Повтор'])->assertOk()->assertJsonPath('feedback.rating', 2);
        $this->assertDatabaseCount('tier_test_feedback', 1);
    }

    public function test_rating_is_required_and_comment_is_optional_with_limit(): void
    {
        [$player, , $test] = $this->completed();
        $this->actingAs($player);
        $url = '/api/tier-tests/'.$test->id.'/feedback';
        foreach ([null, 0, 6, 2.5, 'пять'] as $rating) {
            $this->postJson($url, ['rating' => $rating])->assertUnprocessable()->assertJsonValidationErrors('rating');
        }
        $this->postJson($url, ['rating' => 3, 'comment' => str_repeat('я', 2001)])
            ->assertUnprocessable()->assertJsonValidationErrors('comment');
        $this->postJson($url, ['rating' => 3, 'comment' => str_repeat('я', 2000)])->assertCreated();
    }

    public function test_unfinished_test_cannot_be_reviewed_or_dismissed(): void
    {
        [$player, , $test] = $this->completed(['status' => 'in_progress']);
        $url = '/api/tier-tests/'.$test->id.'/feedback';
        $this->actingAs($player)->postJson($url, ['rating' => 5])->assertUnprocessable();
        $this->postJson($url.'/dismiss')->assertUnprocessable();
        $this->assertDatabaseCount('tier_test_feedback', 0);
    }

    public function test_prompt_cannot_be_dismissed_without_review_even_by_direct_api_call(): void
    {
        [$player, , $test] = $this->completed();
        $url = '/api/tier-tests/'.$test->id.'/feedback/dismiss';
        $this->actingAs($player)->postJson($url)->assertUnprocessable();
        $this->getJson('/api/tier-tests/feedback/pending')->assertJsonPath('tier_test.id', $test->id);
        $this->assertDatabaseCount('tier_test_feedback', 0);
        $this->assertNull($test->fresh()->feedback_dismissed_at);

        DB::table('tier_tests')->where('id', $test->id)->update(['feedback_dismissed_at' => now()]);
        $this->getJson('/api/tier-tests/feedback/pending')->assertJsonPath('tier_test.id', $test->id);
        $this->postJson('/api/tier-tests/'.$test->id.'/feedback', ['rating' => 3])->assertCreated();
        $this->postJson($url)->assertOk();
        $this->getJson('/api/tier-tests/feedback/pending')->assertJsonPath('tier_test', null);
    }

    public function test_admin_filters_reviews_and_stats_use_stars_not_test_scores(): void
    {
        [$player, $tester, $test] = $this->completed();
        TierTestFeedback::create(['tier_test_id' => $test->id, 'user_id' => $player->id, 'tester_id' => $tester->id, 'rating' => 2, 'comment' => 'Нужны пояснения']);
        $otherTest = TierTest::create(['user_id' => $player->id, 'tester_id' => $tester->id, 'mode' => 'bedwars', 'status' => 'completed']);
        TierTestFeedback::create(['tier_test_id' => $otherTest->id, 'user_id' => $player->id, 'tester_id' => $tester->id, 'rating' => 5]);
        $owner = User::factory()->create();
        config(['dot_inbox.owner_id' => $owner->id]);
        $this->actingAs($player)->getJson('/api/admin/testers/feedback')->assertForbidden();
        $this->actingAs($tester)->getJson('/api/admin/testers/feedback')->assertForbidden();
        $this->actingAs($owner)->getJson('/api/admin/testers/feedback?rating=2&search='.$tester->username)
            ->assertOk()->assertJsonPath('total', 1)->assertJsonPath('data.0.comment', 'Нужны пояснения')
            ->assertJsonPath('data.0.user.username', $player->username)->assertJsonPath('data.0.tier_test.mode', 'pvp');
        $stats = collect($this->getJson('/api/admin/testers')->assertOk()->json('testers'))->firstWhere('id', $tester->id);
        $this->assertSame(3.5, $stats['feedback_rating']);
        $this->assertSame(2, $stats['feedback_count']);
        $staff = User::factory()->create();
        $this->putJson('/api/admin/staff-permissions/'.$staff->id, ['permissions' => ['tester-roster']])->assertOk();
        $this->actingAs($staff)->getJson('/api/admin/testers/feedback')->assertOk();
    }
}
