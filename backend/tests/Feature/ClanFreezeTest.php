<?php
namespace Tests\Feature;
use App\Domains\Clan\Models\Clan;
use App\Domains\Clan\Models\ClanCheckin;
use App\Domains\Clan\Models\ClanWar;
use App\Domains\Clan\Models\ClanWarParticipant;
use App\Domains\Clan\Services\ClanFreezeService;
use App\Domains\Clan\Services\ClanOverviewService;
use App\Domains\Players\Services\RatingService;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\Feature\Concerns\ClanFixtures;
use Tests\TestCase;
class ClanFreezeTest extends TestCase {
 use RefreshDatabase,ClanFixtures;
 private function inactive(Clan $clan,int $days=7):void { $clan->forceFill(['last_activity_at'=>now()->subDays($days)])->save(); }
 public function test_freezes_after_exactly_seven_days_and_no_checkins_cannot_bypass_payment():void {
  $clan=$this->clan();$this->inactive($clan);
  $this->actingAs($clan->leader)->postJson('/api/my-clan/checkin')->assertUnprocessable();
  $this->assertNotNull($clan->fresh()->frozen_at);
  $this->assertDatabaseCount('clan_checkins',0);
  $this->assertSame(0,app(ClanFreezeService::class)->freezeDue());
 }
 public function test_new_and_recently_active_clans_stay_active():void {
  $clan=$this->clan();$this->inactive($clan,6);$new=$this->clan();
  $this->assertSame(0,app(ClanFreezeService::class)->freezeDue());
  $this->assertNull($new->fresh()->frozen_at);
  $this->actingAs($clan->leader)->postJson('/api/my-clan/checkin')->assertOk();
  $this->assertTrue($clan->fresh()->last_activity_at->isToday());
 }
 public function test_paid_thaw_is_leader_only_and_cannot_charge_twice():void {
  $leader=$this->user(['apex_coins'=>30000]);$clan=$this->clan($leader);$member=$this->user(['apex_coins'=>30000]);$this->member($clan,$member);
  $this->inactive($clan);app(ClanFreezeService::class)->freezeDue();
  $this->actingAs($member)->postJson('/api/my-clan/thaw')->assertForbidden();
  $this->actingAs($leader)->postJson('/api/my-clan/thaw')->assertOk();
  $this->assertSame(20000,$leader->fresh()->apex_coins);
  $this->assertNull($clan->fresh()->frozen_at);
  $this->assertSame(0,app(ClanFreezeService::class)->freezeDue());
  $this->postJson('/api/my-clan/thaw')->assertUnprocessable();
  $this->assertSame(20000,$leader->fresh()->apex_coins);
  $this->assertDatabaseCount('coin_transactions',1);
 }
 public function test_insufficient_balance_keeps_clan_frozen():void {
  $leader=$this->user(['apex_coins'=>9999]);$clan=$this->clan($leader);$this->inactive($clan);
  $this->actingAs($leader)->postJson('/api/my-clan/thaw')->assertUnprocessable();
  $this->assertNotNull($clan->fresh()->frozen_at);$this->assertSame(9999,$leader->fresh()->apex_coins);
 }
 public function test_frozen_clans_disappear_from_rankings_and_member_tags():void {
  $leader=$this->user();$clan=$this->clan($leader);$this->inactive($clan);app(ClanFreezeService::class)->freezeDue();
  $this->getJson('/api/clans')->assertOk()->assertJsonPath('total',0);
  $this->getJson('/api/clans/top')->assertOk()->assertJsonCount(0,'clans');
  $this->getJson('/api/home')->assertOk()->assertJsonCount(0,'clans');
  $this->assertNull($leader->fresh()->load('clanMember.clan')->clan_tag);
  $this->getJson('/api/ranking')->assertOk()->assertJsonPath('data.0.clan_tag',null);
  $this->getJson('/api/clans/'.$clan->id)->assertOk();
 }
 public function test_war_rating_is_removed_and_restored_without_touching_tier_points():void {
  $leader=$this->user(['apex_coins'=>20000]);$clan=$this->clan($leader);$enemy=$this->clan();
  $war=ClanWar::create(['challenger_clan_id'=>$clan->id,'opponent_clan_id'=>$enemy->id,'created_by'=>$leader->id,'status'=>'completed','winner_clan_id'=>$clan->id]);
  ClanWarParticipant::create(['clan_war_id'=>$war->id,'user_id'=>$leader->id,'clan_id'=>$clan->id]);
  $rating=app(RatingService::class);$before=$rating->breakdown($leader);$this->assertSame(10,$before['war_points']+$before['war_win_points']);
  $this->inactive($clan);app(ClanFreezeService::class)->freezeDue($clan->id);
  $after=$rating->breakdown($leader);$this->assertSame($before['tiers_points'],$after['tiers_points']);$this->assertSame(0,$after['wars']);$this->assertSame($before['total']-10,$leader->fresh()->rating_points);
  app(ClanFreezeService::class)->thaw($leader,$clan->id);$this->assertSame($before['total'],$leader->fresh()->rating_points);
 }
 public function test_creation_charges_twenty_thousand_and_rejects_insufficient_balance():void {
  $poor=$this->user(['apex_coins'=>19999]);$this->actingAs($poor)->postJson('/api/clans',['name'=>'Poor Team','tag'=>'POOR'])->assertUnprocessable();$this->assertDatabaseCount('clans',0);
  $rich=$this->user(['apex_coins'=>25000]);$this->actingAs($rich)->postJson('/api/clans',['name'=>'Rich Team','tag'=>'RICH'])->assertCreated();
  $this->assertDatabaseHas('coin_transactions',['user_id'=>$rich->id,'amount'=>-20000,'source'=>'clan_create']);
  $this->postJson('/api/clans',['name'=>'Duplicate','tag'=>'DUPE'])->assertUnprocessable();$this->assertDatabaseCount('clans',1);
 }
}
