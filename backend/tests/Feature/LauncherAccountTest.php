<?php

namespace Tests\Feature;

use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Http;
use Tests\TestCase;

class LauncherAccountTest extends TestCase
{
    use RefreshDatabase;

    public function test_microsoft_configuration_exposes_only_public_id(): void
    {
        config(['services.microsoft.client_id' => null]);
        $this->getJson('/api/launcher/auth-config')->assertOk()->assertExactJson(['client_id' => null]);
        config(['services.microsoft.client_id' => '12345678-1234-1234-1234-123456789abc']);
        $this->getJson('/api/launcher/auth-config')->assertExactJson(['client_id' => '12345678-1234-1234-1234-123456789abc']);
    }

    public function test_verified_microsoft_profile_binds_official_name_instead_of_user_supplied_name(): void
    {
        Http::fake(['api.minecraftservices.com/minecraft/profile' => Http::response(['id' => str_repeat('a', 32), 'name' => 'RealLicensedName'])]);
        $user = User::factory()->create(['minecraft_username' => 'PreviousName']);
        $this->actingAs($user)->postJson('/api/launcher/accounts/microsoft-link', ['expected_user_id' => $user->id, 'access_token' => str_repeat('x', 30), 'nickname' => 'ImpersonatedName'])->assertOk()->assertJsonPath('nickname', 'RealLicensedName');
        $this->assertSame('RealLicensedName', $user->fresh()->minecraft_username);
        Http::assertSent(fn ($request) => $request->hasHeader('Authorization', 'Bearer '.str_repeat('x', 30)));
    }

    public function test_invalid_license_or_name_claimed_by_another_user_cannot_rebind(): void
    {
        $user = User::factory()->create(['minecraft_username' => 'KeepThisName']);
        $this->postJson('/api/launcher/accounts/microsoft-link', ['expected_user_id' => $user->id, 'access_token' => str_repeat('x', 30)])->assertUnauthorized();
        Http::fake(['api.minecraftservices.com/minecraft/profile' => Http::response([], 401)]);
        $this->actingAs($user)->postJson('/api/launcher/accounts/microsoft-link', ['expected_user_id' => $user->id, 'access_token' => str_repeat('x', 30)])->assertUnprocessable();
        User::factory()->create(['minecraft_username' => 'TakenName']);
        Http::fake(['api.minecraftservices.com/minecraft/profile' => Http::response(['id' => str_repeat('b', 32), 'name' => 'TakenName'])]);
        $this->postJson('/api/launcher/accounts/microsoft-link', ['expected_user_id' => $user->id, 'access_token' => str_repeat('x', 30)])->assertUnprocessable();
        $this->assertSame('KeepThisName', $user->fresh()->minecraft_username);
    }

    public function test_nickname_switch_rejects_account_races_and_reserved_names(): void
    {
        $user = User::factory()->create(['minecraft_username' => 'KeepCurrent']);
        User::factory()->create(['minecraft_username' => 'TakenNickname']);
        $this->actingAs($user)->postJson('/api/launcher/accounts/nickname', ['nickname' => 'WantedNick', 'expected_user_id' => $user->id + 1])->assertForbidden();
        $this->postJson('/api/launcher/accounts/nickname', ['nickname' => 'TakenNickname', 'expected_user_id' => $user->id])->assertUnprocessable();
        $this->postJson('/api/launcher/accounts/nickname', ['nickname' => 'NewMinecraft', 'expected_user_id' => $user->id])->assertOk()->assertJsonPath('nickname', 'NewMinecraft');
        $this->assertSame('NewMinecraft', $user->fresh()->minecraft_username);
    }
}
