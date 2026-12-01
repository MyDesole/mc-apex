<?php

namespace Tests\Feature;

use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Route;
use Tests\TestCase;

class WorldAccessTest extends TestCase
{
    use RefreshDatabase;

    private const WORLD_ROUTES = [
        '/api/world', '/api/world/echo/season', '/api/farm', '/api/pets', '/api/dungeons', '/api/games/miner',
    ];

    public function test_regular_players_can_read_the_world(): void
    {
        $this->actingAs(User::factory()->create(['role' => 'user']));

        foreach (self::WORLD_ROUTES as $url) {
            $this->getJson($url)->assertOk();
        }
    }

    public function test_guests_cannot_read_or_change_player_state(): void
    {
        foreach (self::WORLD_ROUTES as $url) {
            $this->getJson($url)->assertUnauthorized();
        }

        $this->postJson('/api/world/citadel')->assertUnauthorized();
        $this->getJson('/api/pets/top')->assertOk();
    }

    public function test_game_routes_require_authentication_without_an_admin_role(): void
    {
        $count = 0;
        foreach (Route::getRoutes() as $route) {
            $path = $route->uri();
            if ($path === 'api/pets/top' || ! preg_match('~^api/(world|pets|farm|raids|talents|quests|lavka|market|dungeons|games/miner)(/|$)~', $path)) {
                continue;
            }

            $middleware = $route->gatherMiddleware();
            $this->assertContains('auth:sanctum', $middleware, $path);
            $this->assertNotContains('role:admin', $middleware, $path);
            $count++;
        }
        $this->assertGreaterThan(70, $count);
    }
}
