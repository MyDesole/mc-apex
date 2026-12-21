<?php

namespace Tests\Feature;

use App\Domains\Users\Models\User;
use App\Domains\Wallet\Models\CoinTransaction;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class FastBridgeShopTest extends TestCase
{
    use RefreshDatabase;

    public function test_a_purchase_unlocks_fastbridge_content_and_retry_does_not_charge_again(): void
    {
        config(['services.minecraft.server_key' => 'fastbridge-test-key']);
        $user = User::factory()->create(['minecraft_username' => 'BridgeBuyer', 'apex_coins' => 500]);
        $identity = ['nickname' => 'BridgeBuyer', 'account' => $user->username];
        $headers = ['X-Minecraft-Server-Key' => 'fastbridge-test-key'];
        $base = '/api/minecraft/fastbridge/shop';

        $this->postJson($base, $identity)->assertForbidden();
        $this->postJson($base, [...$identity, 'account' => 'WrongAccount'], $headers)->assertForbidden();
        $this->postJson($base, $identity, $headers)->assertOk()->assertJsonPath('balance', 500)->assertJsonCount(0, 'owned');
        $this->postJson($base.'/purchase', [...$identity, 'item' => 'map-winter', 'price' => 1], $headers)->assertUnprocessable();

        $purchase = [...$identity, 'item' => 'map-winter', 'price' => 350];
        $this->postJson($base.'/purchase', $purchase, $headers)->assertOk()->assertJsonPath('balance', 150)->assertJsonPath('owned.0', 'map-winter');
        $this->postJson($base.'/purchase', $purchase, $headers)->assertOk()->assertJsonPath('balance', 150);
        $this->postJson($base.'/purchase', [...$purchase, 'item' => 'map-desert'], $headers)->assertUnprocessable();
        $this->assertSame(1, CoinTransaction::query()->where('user_id', $user->id)->count());
        $this->assertSame(150, (int) $user->fresh()->apex_coins);
    }
}
