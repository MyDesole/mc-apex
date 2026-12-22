<?php

namespace Tests\Feature;

use App\Domains\Games\Frontier\FrontierCampaign;
use App\Domains\Shop\Models\ShopItem;
use App\Domains\Users\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class FrontierCampaignTest extends TestCase
{
    use RefreshDatabase;

    protected function setUp(): void
    {
        parent::setUp();
        config(['frontier.enabled' => true, 'frontier.start_date' => '2026-12-07']);
        CarbonImmutable::setTestNow('2026-12-07 17:00:00+03:00');
    }

    protected function tearDown(): void
    {
        CarbonImmutable::setTestNow();
        parent::tearDown();
    }

    private function act(User $user, string $action, array $fields = []): mixed
    {
        return $this->actingAs($user)->postJson('/api/frontier', ['week' => 0, 'day' => 0, 'action' => $action, ...$fields]);
    }

    public function test_private_operations_require_membership_and_open_slots_are_exclusive(): void
    {
        $this->getJson('/api/frontier')->assertUnauthorized();
        $owner = User::factory()->create();
        $outsider = User::factory()->create();

        $this->act($owner, 'create', ['text' => 'Маяк', 'kind' => 'amber'])->assertOk();
        $this->act($owner, 'open', ['target' => 7, 'open' => false])->assertOk();
        $this->act($owner, 'note', ['target' => 7, 'text' => 'Выходим вечером'])->assertOk();
        $this->actingAs($outsider)->getJson('/api/frontier')->assertOk()->assertJsonPath('operations', []);
        $this->act($outsider, 'order', ['target' => 7, 'kind' => 'claim', 'operation' => true])->assertUnprocessable();
        $this->act($outsider, 'join', ['id' => 1])->assertOk()->assertJsonPath('operations.0.notes.0.text', 'Выходим вечером');
        $this->act($outsider, 'order', ['target' => 7, 'kind' => 'claim', 'operation' => true])->assertOk();
        $this->act($owner, 'order', ['target' => 7, 'kind' => 'claim', 'operation' => true])->assertUnprocessable();
        $this->act($owner, 'remove', ['id' => 1])->assertUnprocessable();
    }

    public function test_sponsor_payment_and_two_weekly_awards_are_idempotent(): void
    {
        $active = User::factory()->create(['apex_coins' => 400000]);
        $idle = User::factory()->create();
        $this->act($active, 'sponsor', ['kind' => 'cup'])->assertOk()->assertJsonPath('funds', 200000);
        $this->act($active, 'sponsor', ['kind' => 'cup'])->assertUnprocessable();
        $this->assertSame(200000, (int) $active->fresh()->apex_coins);
        $this->actingAs($idle)->getJson('/api/frontier')->assertOk();

        foreach ([0 => '2026-12-13', 1 => '2026-12-20'] as $week => $date) {
            $state = json_decode(DB::table('frontier_campaigns')->value('state'), true, flags: JSON_THROW_ON_ERROR);
            $state['week'] = $week;
            $state['day'] = 6;
            $state['finished'] = false;
            $state['score'] = [1000, 0, 0];
            $state['acted'] = [$active->id => true];
            DB::table('frontier_campaigns')->where('id', 1)->update(['state' => json_encode($state, JSON_THROW_ON_ERROR)]);
            CarbonImmutable::setTestNow($date.' 21:00:00+03:00');
            app(FrontierCampaign::class)->run();
            app(FrontierCampaign::class)->run();
            $this->assertDatabaseHas('frontier_awards', ['week' => $week, 'user_id' => $active->id]);
            $this->assertDatabaseMissing('frontier_awards', ['week' => $week, 'user_id' => $idle->id]);
        }

        $ids = ShopItem::query()->where('slug', 'like', 'frontier-%')->where('is_active', false)->pluck('id');
        $this->assertCount(4, $ids);
        $this->assertSame(4, DB::table('user_inventory')->where('user_id', $active->id)->whereIn('shop_item_id', $ids)->count());
    }
}
