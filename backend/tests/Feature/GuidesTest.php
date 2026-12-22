<?php

namespace Tests\Feature;

use App\Domains\Core\Models\SiteSetting;
use App\Domains\Players\Services\PetService;
use App\Domains\Players\Services\WorldService;
use App\Domains\Players\Support\Dungeons;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class GuidesTest extends TestCase
{
    use RefreshDatabase;

    public function test_public_guide_catalog_uses_game_rules_and_current_rating_weights(): void
    {
        SiteSetting::set('rating_match_win', 9);
        $response = $this->getJson('/api/guides')->assertOk()
            ->assertJsonPath('world.max_level', PetService::MAX_LEVEL)
            ->assertJsonPath('world.citadel_price', WorldService::CITADEL_PRICE)
            ->assertJsonPath('rating.match_win', 9)
            ->assertJsonCount(count(Dungeons::DUNGEONS), 'world.dungeons.list')
            ->assertJsonCount(8, 'world.expeditions');
        $this->assertArrayNotHasKey('users', $response->json());
        $this->assertNotEmpty($response->json('world.personal.seeds.legendary'));
    }
}
