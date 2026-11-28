<?php
namespace Tests\Feature;
use App\Domains\Shop\Models\ShopItem;
use App\Domains\Shop\Models\UserInventory;
use App\Domains\Shop\Services\BundleService;
use App\Domains\Users\Models\User;
use Database\Seeders\LunarShadowCollectionSeeder;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class LunarShadowCollectionTest extends TestCase
{
    use RefreshDatabase;
    private User $author;
    private ShopItem $bundle;
    protected function setUp():void {
        parent::setUp();
        $this->author=User::factory()->create(['username'=>'lovekolol','apex_coins'=>1000]);
        $this->seed(LunarShadowCollectionSeeder::class);
        $this->bundle=ShopItem::where('slug','bundle-lunar-shadow')->firstOrFail();
    }
    public function test_buying_grants_eight_exclusives_and_exactly_fifteen_percent_once():void {
        $user=User::factory()->create(['apex_coins'=>100000]);
        $this->actingAs($user)->postJson('/api/shop/'.$this->bundle->id.'/purchase')->assertCreated()->assertJsonPath('paid',65000)->assertJsonPath('balance',35000)->assertJsonCount(10,'granted');
        $this->assertSame(10750,$this->author->fresh()->apex_coins);
        $this->assertDatabaseCount('user_inventory',10);
        $this->assertDatabaseCount('coin_transactions',2);
        $this->assertDatabaseHas('coin_transactions',['user_id'=>$this->author->id,'amount'=>9750,'source'=>'bundle_royalty','actor_id'=>$user->id]);
        $this->postJson('/api/shop/'.$this->bundle->id.'/purchase')->assertUnprocessable();
        $this->assertSame(35000,$user->fresh()->apex_coins);$this->assertSame(10750,$this->author->fresh()->apex_coins);
        $this->assertDatabaseCount('coin_transactions',2);
        $this->postJson('/api/shop/'.$this->bundle->id.'/equip-bundle')->assertOk();
        foreach(['avatar_frame','profile_layout','profile_title','profile_effect','name_effect','chat_bubble','card_theme','cursor_trail','skin_backdrop','profile_entrance'] as $slot)$this->assertSame('lunar_shadow',$user->fresh()->getAttribute($slot));
    }
    public function test_parts_are_not_in_the_store_and_direct_purchases_are_blocked_even_if_misactivated():void {
        $user=User::factory()->create(['apex_coins'=>100000]);
        $items=BundleService::items($this->bundle);$this->assertCount(10,$items);
        foreach($items as $part){
            $this->assertFalse($part->is_active);
            $this->actingAs($user)->postJson('/api/shop/'.$part->id.'/purchase')->assertUnprocessable();
        }
        $part=$items->first();$part->update(['is_active'=>true]);
        $this->postJson('/api/shop/'.$part->id.'/purchase')->assertUnprocessable();
        $this->assertSame(100000,$user->fresh()->apex_coins);$this->assertDatabaseCount('coin_transactions',0);
    }
    public function test_insufficient_funds_never_grants_or_pays_author():void {
        $user=User::factory()->create(['apex_coins'=>64999]);
        $this->actingAs($user)->postJson('/api/shop/'.$this->bundle->id.'/purchase')->assertUnprocessable();
        $this->assertSame(64999,$user->fresh()->apex_coins);$this->assertSame(1000,$this->author->fresh()->apex_coins);
        $this->assertDatabaseCount('user_inventory',0);$this->assertDatabaseCount('coin_transactions',0);
    }
    public function test_failure_during_item_grant_rolls_back_buyer_debit_and_partial_inventory():void {
        $user=User::factory()->create(['apex_coins'=>100000]);
        $dispatcher=\Illuminate\Database\Eloquent\Model::getEventDispatcher();
        $isolated=clone $dispatcher;
        \Illuminate\Database\Eloquent\Model::setEventDispatcher($isolated);
        $count=0;
        $isolated->listen('eloquent.creating: '.UserInventory::class,function()use(&$count){if(++$count===2)throw new \RuntimeException('Simulated inventory failure');});
        try{$this->actingAs($user)->postJson('/api/shop/'.$this->bundle->id.'/purchase')->assertUnprocessable();}
        finally{\Illuminate\Database\Eloquent\Model::setEventDispatcher($dispatcher);}
        $this->assertSame(100000,$user->fresh()->apex_coins);$this->assertSame(1000,$this->author->fresh()->apex_coins);
        $this->assertDatabaseCount('user_inventory',0);$this->assertDatabaseCount('coin_transactions',0);
    }
    public function test_partial_ownership_keeps_fixed_price_and_author_rename_preserves_receiver():void {
        $user=User::factory()->create(['apex_coins'=>100000]);
        UserInventory::create(['user_id'=>$user->id,'shop_item_id'=>BundleService::items($this->bundle)->first()->id,'quantity'=>1,'acquired_at'=>now()]);
        $this->author->update(['username'=>'renamed-author']);
        $this->assertSame(65000,BundleService::present($this->bundle,UserInventory::where('user_id',$user->id)->pluck('shop_item_id')->all())['bundle']['price_for_you']);
        $this->actingAs($user)->postJson('/api/shop/'.$this->bundle->id.'/purchase')->assertCreated()->assertJsonPath('paid',65000)->assertJsonCount(9,'granted');
        $this->assertSame(10750,$this->author->fresh()->apex_coins);
    }
    public function test_invalid_recipient_or_incomplete_bundle_cannot_charge():void {
        $user=User::factory()->create(['apex_coins'=>100000]);
        $metadata=$this->bundle->metadata;$metadata['royalty']['user_id']=999999;$this->bundle->update(['metadata'=>$metadata]);
        $this->actingAs($user)->postJson('/api/shop/'.$this->bundle->id.'/purchase')->assertUnprocessable();
        $metadata['royalty']['user_id']=$this->author->id;$metadata['items'][]='missing-part';$this->bundle->update(['metadata'=>$metadata]);
        $this->postJson('/api/shop/'.$this->bundle->id.'/purchase')->assertUnprocessable();
        $this->assertSame(100000,$user->fresh()->apex_coins);$this->assertDatabaseCount('user_inventory',0);$this->assertDatabaseCount('coin_transactions',0);
    }
    public function test_author_buying_their_own_set_still_requires_full_price_and_has_one_receipt():void {
        $this->author->update(['apex_coins'=>100000]);
        $this->actingAs($this->author)->postJson('/api/shop/'.$this->bundle->id.'/purchase')->assertCreated()->assertJsonPath('balance',44750);
        $this->assertDatabaseCount('coin_transactions',2);$this->assertDatabaseCount('user_inventory',10);
    }
    public function test_existing_full_set_owners_and_buyers_receive_additions_without_payment():void {
        $gifted=User::factory()->create(['apex_coins'=>100000]);
        $buyer=User::factory()->create(['apex_coins'=>50000]);
        $oldSlugs=array_values(array_diff($this->bundle->metadata['items'],['lunar-shadow-scene','lunar-shadow-entrance']));
        foreach(ShopItem::whereIn('slug',$oldSlugs)->get() as $part)UserInventory::create(['user_id'=>$gifted->id,'shop_item_id'=>$part->id,'quantity'=>1,'acquired_at'=>now()]);
        app('db')->table('coin_transactions')->insert(['user_id'=>$buyer->id,'amount'=>-65000,'balance_after'=>50000,'source'=>'purchase','reference_type'=>$this->bundle->getMorphClass(),'reference_id'=>$this->bundle->id,'created_at'=>now(),'updated_at'=>now()]);
        $meta=$this->bundle->metadata;$meta['items']=$oldSlugs;$this->bundle->update(['metadata'=>$meta]);
        $this->seed(LunarShadowCollectionSeeder::class);
        $this->seed(LunarShadowCollectionSeeder::class);
        $this->assertSame(10,UserInventory::where('user_id',$gifted->id)->count());
        $this->assertSame(2,UserInventory::where('user_id',$buyer->id)->count());
        $this->assertSame(100000,$gifted->fresh()->apex_coins);$this->assertSame(50000,$buyer->fresh()->apex_coins);
        $this->assertSame(1000,$this->author->fresh()->apex_coins);
        $this->assertDatabaseCount('coin_transactions',1);
        $this->assertCount(10,$this->bundle->fresh()->metadata['items']);
    }

}
