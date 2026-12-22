<?php

namespace Tests\Feature;

use App\Domains\Minecraft\Services\MinecraftLinkService;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Cache;
use Tests\TestCase;

final class MinecraftBrowserLoginTest extends TestCase
{
    use RefreshDatabase;

    protected function setUp(): void
    {
        parent::setUp();
        config(['services.minecraft.server_key' => 'browser-test-key', 'app.url' => 'https://mc-apex.test']);
        Cache::flush();
    }

    private function player(): User
    {
        return User::factory()->create(['minecraft_username' => 'BrowserPlayer', 'minecraft_linked_at' => now()]);
    }

    private function start(): array
    {
        return $this->withHeaders(['X-Minecraft-Server-Key' => 'browser-test-key'])
            ->postJson('/api/minecraft/auth/browser/start', [
                'nickname' => 'BrowserPlayer', 'uuid' => '069a79f4-44e9-4726-a5be-fca90e38aaf5', 'ip' => '203.0.113.8',
            ])->assertOk()->json();
    }

    private function token(array $challenge): string
    {
        return parse_url($challenge['url'], PHP_URL_FRAGMENT);
    }

    private function poll(array $challenge)
    {
        return $this->withHeaders(['X-Minecraft-Server-Key' => 'browser-test-key'])
            ->postJson('/api/minecraft/auth/browser/poll', ['poll_token' => $challenge['poll_token']]);
    }

    public function test_only_server_can_start_requests_and_only_owner_can_confirm(): void
    {
        $player = $this->player();
        $this->postJson('/api/minecraft/auth/browser/start', [])->assertForbidden();
        $challenge = $this->start();
        $this->poll($challenge)->assertJsonPath('status', 'pending');
        $this->postJson('/api/minecraft/browser-login', ['token' => $this->token($challenge)])->assertUnauthorized();

        $this->actingAs(User::factory()->create())
            ->postJson('/api/minecraft/browser-login/approve', ['token' => $this->token($challenge), 'code' => $challenge['code']])->assertForbidden();
        $this->actingAs($player)->postJson('/api/minecraft/browser-login', ['token' => $this->token($challenge)])
            ->assertOk()->assertJsonPath('nickname', 'BrowserPlayer')->assertHeader('Cache-Control', 'no-store, private');
        $this->poll($challenge)->assertJsonPath('status', 'pending');
    }

    public function test_confirmation_requires_correct_code_and_can_be_consumed_only_once(): void
    {
        $player = $this->player();
        $challenge = $this->start();
        $this->actingAs($player)->postJson('/api/minecraft/browser-login/approve', ['token' => $this->token($challenge), 'code' => '000000'])->assertUnprocessable();
        $this->poll($challenge)->assertJsonPath('status', 'pending');
        $this->postJson('/api/minecraft/browser-login/approve', ['token' => $this->token($challenge), 'code' => $challenge['code']])->assertOk();
        $this->poll($challenge)->assertOk()->assertJsonPath('status', 'approved')->assertJsonPath('player.username', $player->username);
        $this->assertDatabaseHas('users', ['id' => $player->id, 'minecraft_uuid' => '069a79f4-44e9-4726-a5be-fca90e38aaf5']);
        $this->poll($challenge)->assertJsonPath('status', 'expired')->assertJsonMissingPath('player');
        $this->postJson('/api/minecraft/browser-login/approve', ['token' => $this->token($challenge), 'code' => $challenge['code']])->assertGone();
    }

    public function test_expired_cancelled_and_wrong_poll_tokens_cannot_grant_access(): void
    {
        $player = $this->player();
        $challenge = $this->start();
        $this->withHeaders(['X-Minecraft-Server-Key' => 'browser-test-key'])->postJson('/api/minecraft/auth/browser/poll', ['poll_token' => $this->token($challenge)])->assertJsonPath('status', 'expired');
        $this->postJson('/api/minecraft/auth/browser/cancel', ['poll_token' => $challenge['poll_token']])->assertJsonPath('status', 'cancelled');
        $this->actingAs($player)->postJson('/api/minecraft/browser-login/approve', ['token' => $this->token($challenge), 'code' => $challenge['code']])->assertGone();
        $challenge = $this->start();
        $this->travel(6)->minutes();
        $this->poll($challenge)->assertJsonPath('status', 'expired');
        $this->postJson('/api/minecraft/browser-login/approve', ['token' => $this->token($challenge), 'code' => $challenge['code']])->assertGone();
    }

    public function test_password_change_or_nickname_release_revokes_pending_approval_and_remembered_revision(): void
    {
        $player = $this->player();
        $links = app(MinecraftLinkService::class);
        $revision = $links->authRevision($player);
        $challenge = $this->start();
        $this->actingAs($player)->postJson('/api/minecraft/browser-login/approve', ['token' => $this->token($challenge), 'code' => $challenge['code']])->assertOk();
        $player->forceFill(['password' => 'another-password'])->save();
        $this->assertNotSame($revision, $links->authRevision($player));
        $this->poll($challenge)->assertJsonPath('status', 'expired');
        $challenge = $this->start();
        $links->releaseNickname($player);
        $this->poll($challenge)->assertJsonPath('status', 'expired');
    }

    public function test_banned_players_cannot_start_or_restore_game_access(): void
    {
        $player = $this->player();
        $challenge = $this->start();
        $player->forceFill(['is_banned' => true])->save();
        $this->poll($challenge)->assertJsonPath('status', 'expired');
        $this->postJson('/api/minecraft/auth/browser/start', ['nickname' => 'BrowserPlayer', 'uuid' => '069a79f4-44e9-4726-a5be-fca90e38aaf5', 'ip' => '203.0.113.8'])->assertForbidden();
        $this->postJson('/api/minecraft/nickname/resolve', ['nickname' => 'BrowserPlayer'])->assertJsonPath('claimed', false);
    }
}
