<?php
namespace Tests\Feature;

use App\Domains\Users\Models\User;
use App\Domains\Players\Models\PlayerAspectPvp;
use App\Domains\Players\Models\PlayerAspectBedwars;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class RankingSearchPositionTest extends TestCase
{
    use RefreshDatabase;

    public function test_search_preserves_global_positions_and_tie_order_in_each_discipline(): void
    {
        foreach (['overall','pvp','bedwars'] as $mode) {
            $users = [];
            foreach ([90,70,70,20] as $i => $score) {
                $u = User::factory()->create(['username' => $mode.'Needle'.$i, 'rating_points' => $score]);
                if($mode==='pvp')PlayerAspectPvp::create(['user_id'=>$u->id,'block_placing'=>$score,'rotka'=>0,'movement'=>0,'aim'=>0,'game_sense'=>0]);
                if($mode==='bedwars')PlayerAspectBedwars::create(['user_id'=>$u->id,'pvp'=>$score,'game_sense'=>0,'bed_play'=>0,'teamplay'=>0,'building'=>0]);
                $users[] = $u;
            }
            $all = $this->getJson('/api/ranking?mode='.$mode.'&limit=100')->assertOk()->json('data');
            foreach ($users as $u) {
                $expected = collect($all)->firstWhere('id',$u->id)['position'];
                $found = $this->getJson('/api/ranking?mode='.$mode.'&search='.$u->username)->assertOk();
                $found->assertJsonPath('data.0.id',$u->id)->assertJsonPath('data.0.position',$expected);
            }
            $needle = $this->getJson('/api/ranking?mode='.$mode.'&search='.$mode.'Needle&limit=1')->assertOk();
            $cursor=$needle->json('next_cursor');
            $next=$this->getJson('/api/ranking?'.http_build_query(['mode'=>$mode,'search'=>$mode.'Needle','limit'=>1,'cursor'=>$cursor]))->assertOk();
            $row=$next->json('data.0');
            $this->assertSame(collect($all)->firstWhere('id',$row['id'])['position'],$row['position']);
        }
    }
}
