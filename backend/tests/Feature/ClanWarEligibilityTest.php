<?php

namespace Tests\Feature;

use App\Domains\Clan\Models\ClanMember;
use App\Domains\Clan\Models\ClanWar;
use App\Domains\Clan\Services\ClanWarEligibility;
use App\Domains\Tiers\Models\TierTest;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\Feature\Concerns\ClanFixtures;
use Tests\TestCase;

class ClanWarEligibilityTest extends TestCase
{
    use RefreshDatabase, ClanFixtures;

    private function setupWar(int $days = 7, string $testStatus = 'completed'): array
    {
        $this->travelTo(now()->startOfSecond());
        $user = $this->user();
        $clan = $this->clan($user);
        $member = ClanMember::where('user_id', $user->id)->firstOrFail();
        $member->update(['joined_at' => now()->subDays($days)]);
        if ($testStatus !== 'none') {
            TierTest::create(['user_id' => $user->id, 'mode' => 'bedwars', 'status' => $testStatus,
                'result_tier' => $testStatus === 'completed' ? 'E' : null]);
        }
        $enemy = $this->clan($this->user());
        $war = ClanWar::create(['challenger_clan_id' => $clan->id, 'opponent_clan_id' => $enemy->id,
            'created_by' => $user->id, 'status' => 'accepted']);
        return [$user, $member, $war, $clan];
    }

    public function test_exactly_seven_days_and_completed_lowest_tier_allow_join(): void
    {
        [$user, , $war] = $this->setupWar();
        $this->actingAs($user)->postJson("/api/wars/{$war->id}/join")->assertOk();
        $this->assertDatabaseCount('clan_war_participants', 1);
    }

    public function test_one_second_short_of_week_blocks_even_leader(): void
    {
        [$user, $member, $war] = $this->setupWar();
        $member->update(['joined_at' => now()->subDays(7)->addSecond()]);
        $this->actingAs($user)->postJson("/api/wars/{$war->id}/join")->assertStatus(422);
        $this->assertDatabaseCount('clan_war_participants', 0);
    }

    public function test_profile_tier_without_completed_test_does_not_allow_join(): void
    {
        [$user, , $war, $clan] = $this->setupWar(90, 'none');
        $user->update(['tier' => 'S']);
        $this->actingAs($user)->getJson("/api/clans/{$clan->id}")->assertOk()
            ->assertJsonPath('war_eligibility.can_join', false)
            ->assertJsonPath('war_eligibility.has_tier_test', false);
        $this->postJson("/api/wars/{$war->id}/join")->assertStatus(422);
        $this->assertDatabaseCount('clan_war_participants', 0);
    }

    public function test_pending_and_cancelled_tests_do_not_allow_join(): void
    {
        [$user, , $war] = $this->setupWar(30, 'pending');
        $this->actingAs($user)->postJson("/api/wars/{$war->id}/join")->assertStatus(422);
        TierTest::where('user_id', $user->id)->update(['status' => 'cancelled', 'result_tier' => 'S']);
        $this->postJson("/api/wars/{$war->id}/join")->assertStatus(422);
    }

    public function test_rejoining_resets_seniority(): void
    {
        [$user, $member, $war, $clan] = $this->setupWar(90);
        $member->delete();
        $new = $this->member($clan, $user);
        $this->assertSame(1, $new->seniority['level']);
        $this->actingAs($user)->postJson("/api/wars/{$war->id}/join")->assertStatus(422);
    }

    public function test_frozen_clan_cannot_join(): void
    {
        [$user, , $war, $clan] = $this->setupWar(30);
        $clan->forceFill(['frozen_at' => now()])->save();
        $this->actingAs($user)->postJson("/api/wars/{$war->id}/join")->assertStatus(422);
        $this->assertDatabaseCount('clan_war_participants', 0);
    }

    public function test_seniority_levels_use_full_days_and_never_count_future_date(): void
    {
        [, $member] = $this->setupWar();
        foreach ([0 => 1, 6 => 1, 7 => 2, 29 => 2, 30 => 3, 89 => 3, 90 => 4] as $days => $level) {
            $member->joined_at = now()->subDays($days);
            $this->assertSame($level, $member->seniority['level']);
            $this->assertSame($days, $member->seniority['days']);
        }
        $member->joined_at = now()->addDay();
        $this->assertFalse($member->seniority['war_unlocked']);
    }

    public function test_call_skips_new_and_untested_members(): void
    {
        [$leader, , $war, $clan] = $this->setupWar(30);
        $new = $this->user();$this->member($clan, $new);
        $old = $this->user();$this->member($clan, $old, 'member', ['joined_at' => now()->subDays(90)]);
        TierTest::create(['user_id' => $new->id, 'mode' => 'pvp', 'status' => 'completed', 'result_tier' => 'A']);
        $this->actingAs($leader)->postJson("/api/wars/{$war->id}/call", ['user_ids' => [$new->id, $old->id]])->assertStatus(422);
        $this->assertSame(0, $new->notifications()->count());
        $this->assertSame(0, $old->notifications()->count());
    }
}
