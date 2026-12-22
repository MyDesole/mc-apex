<?php
namespace Tests\Feature;
use App\Domains\Users\Models\User;
use App\Domains\Tiers\Models\TierTest;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Notification;
use Tests\TestCase;
class TierTestServersTest extends TestCase {
 use RefreshDatabase;
 private function payload(array $servers):array {return ['mode'=>'pvp','contact_type'=>'discord','contact_value'=>'player','preferred_time'=>'20:00','servers'=>$servers];}
 public function test_servers_are_saved_and_visible_in_queue_detail_and_dashboard():void {
  Notification::fake();$player=User::factory()->create();$tester=User::factory()->tester()->create();
  $servers=['ApexPvP','Minemen Club','Мой сервер'];
  $id=$this->actingAs($player)->postJson('/api/tier-tests',$this->payload([' apexpvp ','MINEMEN CLUB','Мой сервер']))->assertCreated()->assertJsonPath('tier_test.servers',$servers)->json('tier_test.id');
  $this->assertSame($servers,TierTest::findOrFail($id)->servers);
  $this->actingAs($tester)->getJson('/api/tester/tier-tests')->assertOk()->assertJsonPath('data.0.servers',$servers);
  $this->getJson('/api/tester/tier-tests/'.$id)->assertOk()->assertJsonPath('tier_test.servers',$servers);
  $this->postJson('/api/tester/tier-tests/'.$id.'/claim')->assertOk();
  $this->getJson('/api/tester/dashboard')->assertOk()->assertJsonPath('tests.0.servers',$servers);
 }
 public function test_rejects_four_servers_and_does_not_create_a_request():void {
  $this->actingAs(User::factory()->create())->postJson('/api/tier-tests',$this->payload(['one','two','three','four']))->assertUnprocessable()->assertJsonValidationErrors('servers');$this->assertDatabaseCount('tier_tests',0);
 }
 public function test_rejects_duplicates_empty_and_invalid_names():void {
  $this->actingAs(User::factory()->create());
  foreach ([['ApexPvP','apexpvp'],['one',' one '],[' '],[str_repeat('a',81)],[['name'=>'bad']],[]] as $servers) {
   $this->postJson('/api/tier-tests',$this->payload($servers))->assertUnprocessable();
  }
  $this->assertDatabaseCount('tier_tests',0);
 }
 public function test_old_requests_without_servers_remain_readable():void {
  $player=User::factory()->create();$payload=$this->payload(['one']);unset($payload['servers']);
  $this->actingAs($player)->postJson('/api/tier-tests',$payload)->assertCreated()->assertJsonPath('tier_test.servers',[]);
 }
}
