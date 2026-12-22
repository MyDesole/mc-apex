<?php

namespace Tests\Feature;

use App\Domains\Players\Support\EchoStory;
use App\Domains\Shop\Models\ShopItem;
use App\Domains\Shop\Models\UserInventory;
use App\Domains\Shop\Services\InventoryTradeService;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Tests\TestCase;

class EchoCampaignTest extends TestCase
{
    use RefreshDatabase;

    private function player(): User
    {
        return User::factory()->create(['apex_coins' => 12345, 'citadel_unlocked_at' => now()]);
    }

    private function expedition(User $user, bool $recall = false): void
    {
        $item = ShopItem::firstOrCreate(['slug' => 'test-echo-fox'], ['name' => 'Лис', 'type' => 'profile_pet', 'price' => 100, 'effect_value' => 'fox']);
        $pet = UserInventory::create(['user_id' => $user->id, 'shop_item_id' => $item->id, 'quantity' => 1]);
        DB::table('pet_expeditions')->insert([
            'user_id' => $user->id, 'inventory_id' => $pet->id, 'zone' => 'meadow',
            'ends_at' => now()->subDay(), 'claimed_at' => now()->subDay(), 'recalled_at' => $recall ? now()->subDay() : null,
            'created_at' => now()->subDays(2), 'updated_at' => now()->subDay(),
        ]);
    }

    private function clear(User $user, string $dungeon, string $status = 'cleared'): void
    {
        DB::table('dungeon_runs')->insert([
            'user_id' => $user->id, 'dungeon' => $dungeon, 'status' => $status, 'squad' => '[]', 'state' => '{}',
            'created_at' => now()->subDays(3), 'updated_at' => now()->subDays(2),
        ]);
    }

    private function action(array $data)
    {
        return $this->postJson('/api/world/echo/act', $data);
    }

    private function chapter(User $user, int $chapter, ?string $choice = null): void
    {
        $this->action(['action' => 'intro', 'chapter' => $chapter])->assertOk();
        foreach (EchoStory::chapters()[$chapter]['evidence'] as $item) {
            if (str_starts_with($item['requires'], 'visit:')) {
                $this->postJson('/api/world/echo/visit', ['place' => substr($item['requires'], 6)])->assertOk();
            }
            $this->action(['action' => 'collect', 'chapter' => $chapter, 'key' => $item['key']])->assertOk();
        }
        $this->getJson('/api/world/echo/scene?chapter='.$chapter.'&part=outro'.($choice ? '&choice='.$choice : ''))
            ->assertOk()->assertJsonStructure(['lines' => [['speaker', 'text']]]);
        $this->action(['action' => 'complete', 'chapter' => $chapter, 'choice' => $choice])->assertOk();
    }

    private function experienced(User $user): void
    {
        $this->expedition($user);
        foreach (['catacombs', 'sunken', 'forge', 'crypt', 'void'] as $dungeon) {
            $this->clear($user, $dungeon);
        }
        $pet = UserInventory::where('user_id', $user->id)->first();
        DB::table('pet_battles')->insert([
            'user_id' => $user->id, 'inventory_id' => $pet->id, 'opponent_inventory_id' => $pet->id,
            'status' => 'lost', 'state' => '{}', 'created_at' => now()->subDay(), 'updated_at' => now()->subDay(),
        ]);
        DB::table('miner_runs')->insert([
            'user_id' => $user->id, 'grid' => '[]', 'opened' => '[]', 'energy' => 0, 'coins' => 10,
            'status' => 'finished', 'finished_at' => now()->subDay(), 'created_at' => now()->subDay(), 'updated_at' => now()->subDay(),
        ]);
    }

    public function test_auth_and_discovery_require_a_genuine_claim_not_recall(): void
    {
        $this->getJson('/api/world/echo')->assertUnauthorized();
        $user = $this->player();
        $this->actingAs($user)->getJson('/api/world/echo')->assertOk()->assertJsonPath('available', false);
        $this->postJson('/api/world/echo/start')->assertUnprocessable();
        $this->expedition($user, true);
        $this->postJson('/api/world/echo/start')->assertUnprocessable();
        $this->expedition($user);
        $this->postJson('/api/world/echo/start')->assertOk()->assertJsonPath('started', true);
        $this->postJson('/api/world/echo/start')->assertOk();
        $this->assertDatabaseCount('echo_campaigns', 1);
    }

    public function test_locked_scenes_and_fake_evidence_cannot_skip_chapters(): void
    {
        $user = $this->player();
        $this->expedition($user);
        $this->actingAs($user);
        $this->postJson('/api/world/echo/start')->assertOk();
        $this->getJson('/api/world/echo/scene?chapter=6&part=outro')->assertUnprocessable();
        $this->getJson('/api/world/echo/scene?chapter=1&part=epilogue')->assertUnprocessable();
        $this->getJson('/api/world/echo/scene?chapter=1&part=outro')->assertUnprocessable();
        $this->action(['action' => 'complete', 'chapter' => 6])->assertUnprocessable();
        $this->action(['action' => 'collect', 'chapter' => 1, 'key' => 'collar'])->assertUnprocessable();
        $this->action(['action' => 'intro', 'chapter' => 1])->assertOk();
        $this->action(['action' => 'collect', 'chapter' => 1, 'key' => 'collar'])->assertUnprocessable();
        $this->action(['action' => 'collect', 'chapter' => 1, 'key' => 'rift'])->assertUnprocessable();
        $this->action(['action' => 'complete', 'chapter' => 1])->assertUnprocessable();
        $this->postJson('/api/world/echo/visit', ['place' => 'hacked'])->assertUnprocessable();
        $this->getJson('/api/world/echo/scene?chapter=999&part=intro')->assertUnprocessable();
    }

    public function test_full_campaign_counts_old_games_lost_arena_and_rewards_once(): void
    {
        $user = $this->player();
        $this->experienced($user);
        $this->actingAs($user);
        $this->postJson('/api/world/echo/start')->assertOk();
        for ($chapter = 1; $chapter <= 6; $chapter++) {
            $this->chapter($user, $chapter, $chapter === 5 ? 'renar' : null);
        }
        $this->getJson('/api/world/echo')->assertOk()->assertJsonPath('completed', true)->assertJsonPath('seals', 0)
            ->assertJsonCount(14, 'journal')->assertJsonPath('choice', 'renar');
        $this->action(['action' => 'complete', 'chapter' => 6])->assertOk();
        $this->postJson('/api/world/echo/start')->assertOk()->assertJsonPath('completed', true);
        $this->assertSame(2, UserInventory::where('user_id', $user->id)->whereHas('item', fn ($q) => $q->where('slug', 'like', 'echo-%'))->count());
        $this->assertSame(12345, $user->fresh()->apex_coins);
        $reward = UserInventory::where('user_id', $user->id)->whereHas('item', fn ($q) => $q->where('slug', 'echo-witness-title'))->first();
        $this->assertNull($reward->equipped_at);
        $this->assertFalse(InventoryTradeService::tradeable($reward));
        $this->assertFalse($reward->item->is_active);
        $this->getJson('/api/world/echo/scene?chapter=6&part=epilogue')->assertOk()->assertJsonPath('art', 'village');
        $this->getJson('/api/world/echo/scene?chapter=5&part=outro&choice=lika')->assertOk()->assertJsonPath('lines.5.speaker', 'Ренар');
    }

    public function test_other_players_games_and_failed_dungeons_do_not_count(): void
    {
        $user = $this->player();
        $other = $this->player();
        $this->expedition($user);
        $this->experienced($other);
        $this->actingAs($user)->postJson('/api/world/echo/start')->assertOk();
        $this->chapter($user, 1);
        $this->action(['action' => 'intro', 'chapter' => 2])->assertOk();
        $this->clear($user, 'catacombs', 'wiped');
        $this->clear($user, 'sunken');
        $this->postJson('/api/world/echo/visit', ['place' => 'dungeon'])->assertOk();
        $this->action(['action' => 'collect', 'chapter' => 2, 'key' => 'cell'])->assertUnprocessable();
        $this->action(['action' => 'collect', 'chapter' => 2, 'key' => 'arena'])->assertUnprocessable();
        $this->actingAs($other)->getJson('/api/world/echo')->assertOk()->assertJsonPath('started', false)->assertJsonCount(0, 'journal');
    }

    public function test_lika_choice_persists_and_visits_reset_each_chapter(): void
    {
        $user = $this->player();
        $this->experienced($user);
        $this->actingAs($user);
        $this->postJson('/api/world/echo/start')->assertOk();
        for ($chapter = 1; $chapter <= 4; $chapter++) {
            $this->chapter($user, $chapter);
        }
        $this->action(['action' => 'intro', 'chapter' => 5])->assertOk();
        $this->action(['action' => 'collect', 'chapter' => 5, 'key' => 'archive'])->assertUnprocessable();
        foreach (EchoStory::chapters()[5]['evidence'] as $item) {
            if (str_starts_with($item['requires'], 'visit:')) {
                $this->postJson('/api/world/echo/visit', ['place' => substr($item['requires'], 6)])->assertOk();
            }
            $this->action(['action' => 'collect', 'chapter' => 5, 'key' => $item['key']])->assertOk();
        }
        $this->action(['action' => 'complete', 'chapter' => 5])->assertUnprocessable();
        $this->getJson('/api/world/echo/scene?chapter=5&part=outro')->assertUnprocessable();
        $this->action(['action' => 'complete', 'chapter' => 5, 'choice' => 'lika'])->assertOk()->assertJsonPath('choice', 'lika');
        $this->getJson('/api/world/echo/scene?chapter=5&part=outro&choice=renar')->assertOk()->assertJsonPath('lines.5.speaker', 'Лика');
        $this->action(['action' => 'intro', 'chapter' => 6])->assertOk();
        $this->action(['action' => 'collect', 'chapter' => 6, 'key' => 'reserve'])->assertUnprocessable();
    }

    public function test_citadel_visits_cannot_bypass_normal_access(): void
    {
        $user = User::factory()->create(['citadel_unlocked_at' => null]);
        $this->actingAs($user)->postJson('/api/world/echo/visit', ['place' => 'gear'])->assertUnprocessable();
        $this->assertNull($user->fresh()->citadel_unlocked_at);
    }

    public function test_repeat_intro_does_not_reset_evidence_and_future_titles_are_hidden(): void
    {
        $user = $this->player();
        $this->expedition($user);
        $this->actingAs($user)->postJson('/api/world/echo/start')->assertOk();
        $this->action(['action' => 'intro', 'chapter' => 1])->assertOk();
        $this->postJson('/api/world/echo/visit', ['place' => 'museum'])->assertOk();
        $this->action(['action' => 'collect', 'chapter' => 1, 'key' => 'collar'])->assertOk();
        $this->action(['action' => 'collect', 'chapter' => 1, 'key' => 'collar'])->assertOk()->assertJsonCount(1, 'journal');
        $this->action(['action' => 'intro', 'chapter' => 1])->assertOk()->assertJsonCount(1, 'journal')->assertJsonPath('chapters.5.title', 'Глава 6');
    }
}
