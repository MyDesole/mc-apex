<?php
namespace Tests\Feature;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Route;
use Tests\TestCase;
class WorldDevelopmentAccessTest extends TestCase
{
 use RefreshDatabase;
 public function test_non_administrators_cannot_read_or_mutate_the_world(): void
 {
  foreach(['user','tester','moderator','server_admin'] as $role){
   $this->actingAs(User::factory()->create(['role'=>$role]));
   foreach(['/api/world','/api/world/echo/season','/api/world/echo/quarter','/api/farm','/api/pets','/api/dungeons','/api/games/miner'] as $url)$this->getJson($url)->assertForbidden();
   foreach(['/api/world/citadel','/api/world/echo/season/start','/api/farm/personal/unlock','/api/games/miner/start','/api/market/sell-material'] as $url)$this->postJson($url,[])->assertForbidden();
  }
 }
 public function test_administrators_and_curators_keep_access(): void
 {
  foreach(['admin','curator'] as $role){
   $this->actingAs(User::factory()->create(['role'=>$role]));
   $this->getJson('/api/world')->assertOk();
   $this->getJson('/api/world/echo/season')->assertOk();
  }
 }
 public function test_every_game_route_is_protected_and_other_site_features_stay_separate(): void
 {
  $count=0;
  foreach(Route::getRoutes() as $route){
   $path=$route->uri();
   if(preg_match('~^api/(world|pets|farm|raids|talents|quests|lavka|market|dungeons|games/miner)(/|$)~',$path)){
    $this->assertContains('role:admin',$route->gatherMiddleware(),$path);$count++;
   }
   if(in_array($path,['api/home/me','api/wallet','api/shop/{shopItem}/purchase']))$this->assertNotContains('role:admin',$route->gatherMiddleware(),$path);
  }
  $this->assertGreaterThan(70,$count);
 }
}
