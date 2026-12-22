<?php

namespace Tests\Feature;

use App\Domains\Clan\Models\Clan;
use App\Domains\Clan\Models\ClanMember;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class MinecraftTabTest extends TestCase
{
    use RefreshDatabase;

    public function test_tab_fields_keep_original_rank_style_separate_tier_and_clan_colour(): void
    {
        config(['services.minecraft.server_key' => 'tab-test-key']);
        $user = User::factory()->create(['minecraft_username' => 'TabUser', 'tier' => 'C']);
        $clan = Clan::create(['name' => 'Tab Clan', 'tag' => 'TAG', 'leader_id' => $user->id, 'banner_color' => '#ff5555']);
        ClanMember::create(['user_id' => $user->id, 'clan_id' => $clan->id, 'role' => 'leader']);
        foreach (['vip', 'admin'] as $rank) {
            DB::table('server_rank_grants')->insert(['user_id' => $user->id, 'rank' => $rank, 'source' => 'admin', 'created_at' => now(), 'updated_at' => now()]);
        }
        DB::table('server_rank_grants')->insert(['user_id' => $user->id, 'rank' => 'curator', 'source' => 'admin', 'expires_at' => now()->subMinute(), 'created_at' => now(), 'updated_at' => now()]);
        $this->getJson('/api/minecraft/tiers?nicks=TabUser')->assertForbidden();
        $this->withHeaders(['X-Minecraft-Server-Key' => 'tab-test-key'])->getJson('/api/minecraft/tiers?nicks=TabUser')->assertOk()
            ->assertJsonPath('tiers.0.clan_color', '#ff5555')->assertJsonPath('tiers.0.clan_tag', 'TAG')
            ->assertJsonPath('tiers.0.tab_prefix', '&c&lᴀᴅᴍɪɴ &r')->assertJsonPath('tiers.0.tab_tier', '&b&lC&r');
        $clan->forceFill(['frozen_at' => now()])->save();
        $this->getJson('/api/minecraft/tiers?nicks=TabUser')->assertOk()->assertJsonPath('tiers.0.clan_color', null)->assertJsonPath('tiers.0.clan_tag', null);
    }

    public function test_player_without_privilege_gets_only_their_tier(): void
    {
        config(['services.minecraft.server_key' => 'tab-test-key']);
        User::factory()->create(['minecraft_username' => 'TabNew', 'tier' => 'E']);
        $this->withHeaders(['X-Minecraft-Server-Key' => 'tab-test-key'])->getJson('/api/minecraft/tiers?nicks=TabNew')->assertOk()
            ->assertJsonPath('tiers.0.tab_prefix', '')->assertJsonPath('tiers.0.tab_tier', '&7&lE&r')->assertJsonPath('tiers.0.clan_color', null);
    }
}
