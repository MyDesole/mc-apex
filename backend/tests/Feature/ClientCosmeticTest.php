<?php

namespace Tests\Feature;

use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class ClientCosmeticTest extends TestCase
{
    use RefreshDatabase;

    public function test_purchase_uses_server_price_and_charges_only_once(): void
    {
        $user = User::factory()->create(['apex_coins' => 1000000]);
        $this->getJson('/api/launcher/cosmetics')->assertUnauthorized();
        $this->actingAs($user)->postJson('/api/launcher/cosmetics/purchase', ['slug' => 'void_wings', 'expected_price' => 1])->assertUnprocessable();
        $this->assertSame(1000000, (int) $user->fresh()->apex_coins);
        $this->postJson('/api/launcher/cosmetics/purchase', ['slug' => 'void_wings', 'expected_price' => 400000])->assertOk()->assertJsonPath('balance', 600000);
        $this->postJson('/api/launcher/cosmetics/purchase', ['slug' => 'void_wings', 'expected_price' => 400000])->assertOk()->assertJsonPath('balance', 600000);
        $this->assertDatabaseCount('client_cosmetics', 1);
        $this->assertSame(1, DB::table('coin_transactions')->where('user_id', $user->id)->where('source', 'purchase')->count());
        $this->assertSame(400000, (int) $user->fresh()->apex_coins_spent);
    }

    public function test_insufficient_balance_or_unknown_items_leave_no_purchase(): void
    {
        $user = User::factory()->create(['apex_coins' => 100]);
        $this->actingAs($user)->postJson('/api/launcher/cosmetics/purchase', ['slug' => 'void_wings', 'expected_price' => 400000])->assertUnprocessable();
        $this->postJson('/api/launcher/cosmetics/purchase', ['slug' => 'unknown', 'expected_price' => 100])->assertNotFound();
        $this->assertDatabaseCount('client_cosmetics', 0);
        $this->assertSame(100, (int) $user->fresh()->apex_coins);
    }

    public function test_equipping_requires_ownership_and_keeps_one_item_per_category(): void
    {
        $user = User::factory()->create(['apex_coins' => 2000000]);
        $this->actingAs($user)->putJson('/api/launcher/cosmetics/equip', ['category' => 'wings', 'slug' => 'void_wings'])->assertUnprocessable();
        foreach (['void_wings' => 400000, 'crimson_wings' => 550000, 'halo' => 200000] as $slug => $price) {
            $this->postJson('/api/launcher/cosmetics/purchase', ['slug' => $slug, 'expected_price' => $price])->assertOk();
        }
        foreach (['void_wings', 'crimson_wings'] as $slug) {
            $this->putJson('/api/launcher/cosmetics/equip', ['category' => 'wings', 'slug' => $slug])->assertOk();
        }
        $this->assertSame(1, DB::table('client_cosmetics')->where('equipped', true)->count());
        $this->putJson('/api/launcher/cosmetics/equip', ['category' => 'hat', 'slug' => 'halo'])->assertOk();
        $this->putJson('/api/launcher/cosmetics/equip', ['category' => 'wings', 'slug' => 'halo'])->assertUnprocessable();
        $this->putJson('/api/launcher/cosmetics/equip', ['category' => 'wings', 'slug' => null])->assertOk();
        $this->assertSame(1, DB::table('client_cosmetics')->where('equipped', true)->count());
        $other = User::factory()->create();
        $this->actingAs($other)->putJson('/api/launcher/cosmetics/equip', ['category' => 'hat', 'slug' => 'halo'])->assertUnprocessable();
    }

    public function test_badge_expires_after_client_disconnect_and_public_api_exposes_only_equipped_items(): void
    {
        Cache::flush();
        $user = User::factory()->create(['minecraft_username' => 'CosmeticPlayer', 'apex_coins' => 1000000]);
        $this->actingAs($user)->postJson('/api/launcher/cosmetics/purchase', ['slug' => 'halo', 'expected_price' => 200000])->assertOk();
        $this->postJson('/api/mod/client-players', ['nicks' => ['CosmeticPlayer']])->assertJsonPath('players.0.client', false)->assertJsonCount(0, 'players.0.cosmetics');
        $this->putJson('/api/launcher/cosmetics/equip', ['category' => 'hat', 'slug' => 'halo'])->assertOk();
        $this->postJson('/api/launcher/cosmetics/heartbeat')->assertOk();
        $response = $this->postJson('/api/mod/client-players', ['nicks' => ['cosmeticplayer']])->assertJsonPath('players.0.client', true)->assertJsonPath('players.0.cosmetics.0', 'halo');
        $this->assertSame(['nick', 'client', 'cosmetics'], array_keys($response->json('players.0')));
        $this->travel(91)->seconds();
        $this->postJson('/api/mod/client-players', ['nicks' => ['CosmeticPlayer']])->assertJsonPath('players.0.client', false);
    }
}
