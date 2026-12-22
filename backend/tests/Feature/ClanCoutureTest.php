<?php
namespace Tests\Feature;
use App\Domains\Clan\Services\ClanCoutureService;
use App\Domains\Clan\Models\ClanMember;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\Feature\Concerns\ClanFixtures;
use Tests\TestCase;

class ClanCoutureTest extends TestCase
{
 use RefreshDatabase, ClanFixtures;
 public function test_catalog_is_cosmetic_only_and_purchase_is_permanent_and_idempotent():void {
  $user=$this->user(['apex_coins'=>200000]);$clan=$this->clan($user);$power=$clan->fresh()->power;
  $this->actingAs($user)->getJson('/api/my-clan/style')->assertOk()->assertJsonCount(9,'premium')->assertJsonPath('premium.0.owned',false);
  $this->postJson('/api/my-clan/style/purchase',['item'=>'observatory'])->assertOk()->assertJsonPath('balance',110000)->assertJsonPath('premium.0.owned',true);
  $this->postJson('/api/my-clan/style/purchase',['item'=>'observatory'])->assertOk()->assertJsonPath('balance',110000);
  $this->assertDatabaseCount('coin_transactions',1);
  $this->assertSame(['observatory'],$clan->fresh()->cosmetics_owned);
  $this->assertSame($power,$clan->fresh()->power);
  $this->assertEmpty(ClanCoutureService::equipped($clan->fresh()));
  $this->putJson('/api/my-clan/style/equipment',['equipment'=>['banner'=>'observatory']])->assertOk()->assertJsonPath('current.cosmetics.banner','observatory');
  $public=$this->getJson('/api/clans/'.$clan->id)->assertOk();
  $public->assertJsonMissingPath('clan.cosmetics_owned');
  $new=$this->user();$this->member($clan,$new);
  ClanMember::where('clan_id',$clan->id)->where('user_id',$user->id)->update(['role'=>'member']);
  ClanMember::where('clan_id',$clan->id)->where('user_id',$new->id)->update(['role'=>'leader']);
  $clan->update(['leader_id'=>$new->id]);
  $this->actingAs($new)->getJson('/api/my-clan/style')->assertOk()->assertJsonPath('premium.0.owned',true)->assertJsonPath('current.cosmetics.banner','observatory');
 }
 public function test_insufficient_funds_unknown_item_and_non_leader_do_not_charge():void {
  $user=$this->user(['apex_coins'=>100]);$clan=$this->clan($user);
  $this->actingAs($user)->postJson('/api/my-clan/style/purchase',['item'=>'citadel'])->assertUnprocessable();
  $this->postJson('/api/my-clan/style/purchase',['item'=>'fake'])->assertUnprocessable();
  $member=$this->user(['apex_coins'=>500000]);$this->member($clan,$member,'officer');
  $this->actingAs($member)->postJson('/api/my-clan/style/purchase',['item'=>'citadel'])->assertForbidden();
  $this->putJson('/api/my-clan/style/equipment',['equipment'=>['banner'=>null]])->assertForbidden();
  $this->assertSame(100,$user->fresh()->apex_coins);$this->assertSame(500000,$member->fresh()->apex_coins);
  $this->assertEmpty($clan->fresh()->cosmetics_owned);$this->assertDatabaseCount('coin_transactions',0);
 }
 public function test_equipment_is_validated_and_can_be_reset_without_rebuying():void {
  $user=$this->user(['apex_coins'=>500000]);$clan=$this->clan($user);$this->actingAs($user);
  $this->putJson('/api/my-clan/style/equipment',['equipment'=>['banner'=>'observatory']])->assertUnprocessable();
  foreach(['observatory','orbit','etched'] as $key)$this->postJson('/api/my-clan/style/purchase',['item'=>$key])->assertOk();
  $this->putJson('/api/my-clan/style/equipment',['equipment'=>['banner'=>'orbit']])->assertUnprocessable();
  $this->putJson('/api/my-clan/style/equipment',['equipment'=>['power'=>'orbit']])->assertUnprocessable();
  $this->putJson('/api/my-clan/style/equipment',['equipment'=>['banner'=>'observatory','crest_effect'=>'orbit','finish'=>'etched']])->assertOk()->assertJsonPath('current.cosmetics.finish','etched');
  $this->putJson('/api/my-clan/style/equipment',['equipment'=>['banner'=>null,'crest_effect'=>null,'finish'=>null]])->assertOk()->assertJsonPath('current.cosmetics',[]);
  $this->assertCount(3,$clan->fresh()->cosmetics_owned);$this->assertDatabaseCount('coin_transactions',3);
 }
 public function test_public_payload_does_not_render_injected_unowned_items():void {
  $clan=$this->clan();$clan->forceFill(['cosmetics_equipped'=>['banner'=>'citadel']])->save();
  $this->assertSame([],ClanCoutureService::equipped($clan->fresh()));
 }
}
