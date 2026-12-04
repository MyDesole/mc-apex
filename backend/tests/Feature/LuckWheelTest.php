<?php

namespace Tests\Feature;

use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Tests\TestCase;

class LuckWheelTest extends TestCase
{
    use RefreshDatabase;

    public function test_spin_spends_tokens_and_grants_exactly_one_prize_even_when_retried(): void
    {
        $user = User::factory()->create(['apex_coins' => 100]);
        $user->forceFill(['pet_tokens' => 3])->save();
        $this->actingAs($user);

        $state = $this->getJson('/api/world/luck')->assertOk()->assertJsonPath('cost', 3);
        $this->assertSame(100, array_sum(array_column($state->json('prizes'), 'chance')));

        $payload = ['request_id' => (string) Str::uuid()];
        $first = $this->postJson('/api/world/luck/spin', $payload)->assertOk()->assertJsonPath('tokens', 0);
        $spin = $first->json('spin');
        $prize = $spin['prize'];
        $this->assertContains($prize, $state->json('prizes'));
        $this->postJson('/api/world/luck/spin', $payload)->assertOk()->assertExactJson($first->json());

        $this->getJson('/api/world/luck')->assertOk()->assertJsonPath('history.0', $spin);
        $this->assertDatabaseCount('pet_luck_spins', 1);
        $this->assertSame(0, (int) $user->fresh()->pet_tokens);

        if (isset($prize['material'])) {
            $this->assertDatabaseHas('dungeon_materials', [
                'user_id' => $user->id,
                'material' => $prize['material'],
                'quantity' => $prize['amount'],
            ]);
            $this->assertSame(100, (int) $user->fresh()->apex_coins);
        } else {
            $this->assertSame(100 + $prize['amount'], (int) $user->fresh()->apex_coins);
            $this->assertSame(1, DB::table('coin_transactions')->where('idempotency_key', "pet-luck:{$spin['id']}")->count());
        }
    }

    public function test_spin_requires_auth_valid_request_and_enough_tokens(): void
    {
        $payload = ['request_id' => (string) Str::uuid()];
        $this->getJson('/api/world/luck')->assertUnauthorized();
        $this->postJson('/api/world/luck/spin', $payload)->assertUnauthorized();

        $user = User::factory()->create();
        $user->forceFill(['pet_tokens' => 2])->save();
        $this->actingAs($user)->postJson('/api/world/luck/spin', ['request_id' => 'bad'])
            ->assertUnprocessable()->assertJsonValidationErrors('request_id');
        $this->postJson('/api/world/luck/spin', $payload)
            ->assertUnprocessable()->assertJsonValidationErrors('tokens');
        $this->assertDatabaseCount('pet_luck_spins', 0);
        $this->assertSame(2, (int) $user->fresh()->pet_tokens);
    }
}
