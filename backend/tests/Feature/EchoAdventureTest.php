<?php

namespace Tests\Feature;

use App\Domains\Players\Support\EchoSeason;
use App\Domains\Shop\Models\ShopItem;
use App\Domains\Shop\Models\UserInventory;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use PHPUnit\Framework\Attributes\DataProvider;
use Tests\TestCase;

class EchoAdventureTest extends TestCase
{
    use RefreshDatabase;

    private string $url = '/api/world/echo/season';

    private function player(bool $experienced = true): User
    {
        $u = User::factory()->create(['citadel_unlocked_at' => now(), 'apex_coins' => 54321]);
        if ($experienced) {
            $item = ShopItem::firstOrCreate(['slug' => 'echo-test-pet'], ['name' => 'Лис', 'type' => 'profile_pet', 'effect_value' => 'fox', 'price' => 100]);
            $pet = UserInventory::create(['user_id' => $u->id, 'shop_item_id' => $item->id, 'quantity' => 1]);
            foreach ([1, 2] as $n) {
                DB::table('pet_expeditions')->insert(['user_id' => $u->id, 'inventory_id' => $pet->id, 'zone' => 'forest', 'reward' => '{}', 'ends_at' => now()->subDays($n), 'claimed_at' => now()->subDays($n), 'created_at' => now()->subDays(3), 'updated_at' => now()]);
            }
            foreach (['catacombs', 'sunken', 'forge', 'crypt', 'void'] as $d) {
                DB::table('dungeon_runs')->insert(['user_id' => $u->id, 'dungeon' => $d, 'status' => 'cleared', 'squad' => '[]', 'state' => '{}', 'created_at' => now()->subDay(), 'updated_at' => now()]);
            }
            DB::table('miner_runs')->insert(['user_id' => $u->id, 'grid' => '[]', 'opened' => '[]', 'energy' => 0, 'coins' => 1, 'status' => 'finished', 'created_at' => now()->subDay(), 'updated_at' => now()]);
            DB::table('pet_battles')->insert(['user_id' => $u->id, 'inventory_id' => $pet->id, 'opponent_inventory_id' => $pet->id, 'status' => 'lost', 'state' => '{}', 'created_at' => now()->subDay(), 'updated_at' => now()]);
        }
        $this->actingAs($u);

        return $u;
    }

    private function act(int $chapter, string $action, array $data = [])
    {
        return $this->postJson($this->url.'/act', ['chapter' => $chapter, 'action' => $action] + $data);
    }

    private function collectChapter(int $chapter): void
    {
        $this->act($chapter, 'intro')->assertOk();
        foreach (EchoSeason::chapters()[$chapter]['evidence'] as $o) {
            foreach ((array) $o['requires'] as $require) {
                if (str_starts_with($require, 'visit:')) {
                    $this->postJson($this->url.'/visit', ['place' => substr($require, 6)])->assertOk();
                }
            }
            if (isset($o['activity'])) {
                $this->postJson($this->url.'/activity', ['kind' => 'main', 'key' => $o['key'], 'chapter' => $chapter, 'answers' => $o['activity']['answer']])->assertOk();
            }
            $this->act($chapter, 'collect', ['key' => $o['key']])->assertOk();
        }
    }

    private function quest(string $key): void
    {
        $config = EchoSeason::quests()[$key];
        foreach ($config['steps'] as $step => $s) {
            foreach ((array) $s['requires'] as $require) {
                if (str_starts_with($require, 'visit:')) {
                    $this->postJson($this->url.'/visit', ['place' => substr($require, 6)])->assertOk();
                }
            }
            $chapter = DB::table('echo_adventures')->where('user_id', auth()->id())->value('chapter');
            $this->getJson($this->url.'/scene?'.http_build_query(['chapter' => min($chapter, 10), 'part' => 'side', 'quest' => $key, 'step' => $step]))->assertOk()->assertJsonPath('replay', false);
            if (isset($s['activity'])) {
                $this->postJson($this->url.'/activity', ['kind' => 'side', 'key' => $key, 'chapter' => min($chapter, 10), 'step' => $step, 'answers' => $s['activity']['answer']])->assertOk();
            }
            $this->postJson($this->url.'/side', ['quest' => $key, 'step' => $step])->assertOk();
        }
    }

    private function reachFinal(string $prep = 'none', bool $trust = true): User
    {
        $u = $this->player();
        $this->postJson($this->url.'/start')->assertOk();
        for ($n = 1; $n <= 9; $n++) {
            $this->collectChapter($n);
            $choice = match ($n) {
                2 => $trust ? 'invite' : 'shelter',7 => $trust ? 'listen' : 'direct',9 => 'renar',default => null
            };
            if ($n === 9) {
                foreach (EchoSeason::quests() as $key => $q) {
                    if ($prep === 'all' || ($prep === 'reserve' && in_array($key, ['bran', 'sava', 'vel'], true))) {
                        $this->quest($key);
                    }
                }
            }
            $this->getJson($this->url.'/scene?'.http_build_query(['chapter' => $n, 'part' => 'outro', 'choice' => $choice]))->assertOk();
            $this->act($n, 'complete', ['choice' => $choice])->assertOk();
        }
        $this->collectChapter(10);

        return $u;
    }

    public function test_new_season_auth_start_and_legacy_are_independent(): void
    {
        $this->getJson($this->url)->assertUnauthorized();
        $u = $this->player();
        $this->postJson('/api/world/echo/start')->assertOk();
        $old = (array) DB::table('echo_campaigns')->where('user_id', $u->id)->first();
        $this->postJson($this->url.'/start')->assertOk()->assertJsonPath('total', 10)->assertJsonCount(8, 'side_quests');
        $this->postJson($this->url.'/start')->assertOk();
        $this->assertSame($old, (array) DB::table('echo_campaigns')->where('user_id', $u->id)->first());
        $this->getJson('/api/world/echo/scene?chapter=1&part=intro')->assertOk()->assertJsonCount(9, 'lines');
        $this->assertDatabaseCount('echo_adventures', 1);
    }

    public function test_main_and_side_steps_cannot_be_spoofed_or_skipped(): void
    {
        $this->player(false);
        $this->postJson($this->url.'/start')->assertOk();
        $this->act(10, 'complete', ['ending' => 'witnesses'])->assertUnprocessable();
        $this->act(1, 'collect', ['key' => 'arrival', 'ready' => true])->assertUnprocessable();
        $this->getJson($this->url.'/scene?chapter=10&part=outro&ending=silence')->assertUnprocessable();
        $this->postJson($this->url.'/side', ['quest' => 'bran', 'step' => 0])->assertUnprocessable();
        $this->postJson($this->url.'/side', ['quest' => 'tessa', 'step' => 2])->assertUnprocessable();
        $this->act(1, 'intro')->assertOk();
        $this->act(1, 'collect', ['key' => 'arrival'])->assertUnprocessable();
        $this->postJson($this->url.'/visit', ['place' => 'not-a-building'])->assertUnprocessable();
        $this->postJson($this->url.'/side', ['quest' => 'tessa', 'step' => 0])->assertUnprocessable();
        $this->getJson($this->url.'/scene?chapter=1&part=side&quest=tessa&step=1')->assertUnprocessable();
    }

    public static function endings(): array
    {
        return [['morning', 'reserve'], ['keeper', 'none'], ['departure', 'reserve'], ['silence', 'none'], ['witnesses', 'all']];
    }

    #[DataProvider('endings')]
    public function test_each_ending_can_be_completed_replayed_and_paid_once(string $ending, string $prep): void
    {
        $u = $this->reachFinal($prep);
        $this->getJson($this->url.'/scene?chapter=10&part=outro&ending='.$ending)->assertOk()->assertJsonPath('ending', $ending);
        $payload = ['ending' => $ending, 'confirmation' => $ending === 'silence' ? 'Я выбираю Час тишины' : null];
        $this->act(10, 'complete', $payload)->assertOk()->assertJsonPath('completed', true)->assertJsonPath('ending.key', $ending);
        $this->act(10, 'complete', $payload)->assertOk();
        $this->assertSame(2, UserInventory::where('user_id', $u->id)->whereHas('item', fn ($q) => $q->where('slug', 'like', 'echo-%')->where('slug', '!=', 'echo-test-pet'))->count());
        $this->assertSame(54321, $u->fresh()->apex_coins);
        $this->getJson($this->url.'/scene?chapter=10&part=epilogue')->assertOk();
        $this->getJson($this->url.'/scene?chapter=10&part=outro&ending=invalid')->assertUnprocessable();
        $this->getJson($this->url.'/scene?chapter=10&part=outro')->assertOk()->assertJsonPath('ending', $ending);
    }

    public function test_preparation_trust_and_witnesses_are_checked_by_server(): void
    {
        $this->reachFinal('none', false);
        foreach (['morning', 'departure', 'witnesses'] as $ending) {
            $this->getJson($this->url.'/scene?chapter=10&part=outro&ending='.$ending)->assertUnprocessable();
            $this->act(10, 'complete', ['ending' => $ending, 'prepared' => true, 'trust' => 99])->assertUnprocessable();
        }
        $this->act(10, 'complete', ['ending' => 'silence'])->assertUnprocessable();
        $this->act(10, 'complete', ['ending' => 'silence', 'confirmation' => 'да'])->assertUnprocessable();
        $this->getJson($this->url)->assertOk()->assertJsonPath('completed', false);
    }

    public function test_full_reserve_alone_does_not_unlock_departure_or_secret(): void
    {
        $this->reachFinal('reserve', false);
        $this->getJson($this->url.'/scene?chapter=10&part=outro&ending=morning')->assertOk();
        foreach (['keeper', 'departure', 'witnesses'] as $ending) {
            $this->getJson($this->url.'/scene?chapter=10&part=outro&ending='.$ending)->assertUnprocessable();
        }
    }

    public function test_keeper_can_finish_preparation_and_be_freed_without_duplicate_rewards(): void
    {
        $u = $this->reachFinal();
        $this->act(10, 'complete', ['ending' => 'keeper'])->assertOk();
        $this->postJson($this->url.'/release')->assertUnprocessable();
        foreach (['bran', 'sava', 'vel'] as $key) {
            $this->quest($key);
        }
        $this->getJson($this->url)->assertOk()->assertJsonPath('can_release', true);
        $this->getJson($this->url.'/scene?chapter=10&part=release')->assertOk();
        $this->postJson($this->url.'/release')->assertOk()->assertJsonPath('ending.key', 'morning')->assertJsonPath('ending_history', ['keeper', 'morning']);
        $this->postJson($this->url.'/release')->assertOk();
        $this->assertSame(2, UserInventory::where('user_id', $u->id)->whereHas('item', fn ($q) => $q->whereIn('slug', ['echo-witness-title', 'echo-footprint-badge']))->count());
    }

    public function test_side_retries_are_idempotent_and_cannot_read_other_players_progress(): void
    {
        $u = $this->player();
        $this->postJson($this->url.'/start')->assertOk();
        $this->act(1, 'intro')->assertOk();
        $this->postJson($this->url.'/visit', ['place' => 'farm'])->assertOk();
        $this->postJson($this->url.'/side', ['quest' => 'tessa', 'step' => 0])->assertOk();
        $this->postJson($this->url.'/side', ['quest' => 'tessa', 'step' => 0])->assertOk();
        $this->assertSame(1, json_decode(DB::table('echo_adventures')->where('user_id', $u->id)->value('quests'), true)['tessa']);
        $this->getJson($this->url.'/scene?chapter=1&part=side&quest=tessa&step=0')->assertOk()->assertJsonPath('replay', true);
        $other = $this->player(false);
        $this->postJson($this->url.'/start')->assertOk();
        $this->getJson($this->url.'/scene?chapter=1&part=side&quest=tessa&step=0')->assertUnprocessable();
        $this->assertNotEquals($u->id, $other->id);
    }

    public function test_citadel_access_is_still_required_and_lavka_is_valid(): void
    {
        $u = $this->player(false);
        $u->forceFill(['citadel_unlocked_at' => null])->save();
        $this->postJson($this->url.'/start')->assertOk();
        $this->act(1, 'intro')->assertOk();
        $this->postJson($this->url.'/visit', ['place' => 'gear'])->assertUnprocessable();
        $this->postJson($this->url.'/visit', ['place' => 'lavka'])->assertOk();
    }

    public function test_activity_answers_are_private_and_cannot_be_faked_or_skipped(): void
    {
        $u = $this->player();
        $this->postJson($this->url.'/start')->assertOk();
        foreach ([1, 2] as $chapter) {
            $this->collectChapter($chapter);
            $this->act($chapter, 'complete', ['choice' => $chapter === 2 ? 'invite' : null])->assertOk();
        }
        $this->act(3, 'intro')->assertOk();
        $state = $this->getJson($this->url)->assertOk()->json();
        $this->assertArrayNotHasKey('answer', $state['objectives'][0]['activity']);
        $this->assertArrayNotHasKey('explanation', $state['objectives'][0]['activity']);
        $this->act(3, 'collect', ['key' => 'cell'])->assertUnprocessable();
        $before = DB::table('echo_adventures')->where('user_id', $u->id)->value('activities');
        $this->postJson($this->url.'/activity', ['kind' => 'main', 'key' => 'cell', 'chapter' => 3, 'answers' => ['nest']])->assertUnprocessable();
        $this->postJson($this->url.'/activity', ['kind' => 'main', 'key' => 'cell', 'chapter' => 3, 'answers' => ['nest', 'bowl', 'marks', 'fake']])->assertUnprocessable();
        $this->postJson($this->url.'/activity', ['kind' => 'main', 'key' => 'cell', 'chapter' => 3, 'answers' => ['nest', 'nest', 'nest']])->assertUnprocessable();
        $this->assertSame($before, DB::table('echo_adventures')->where('user_id', $u->id)->value('activities'));
        $this->postJson($this->url.'/activity', ['kind' => 'main', 'key' => 'cell', 'chapter' => 3, 'answers' => ['marks', 'bowl', 'nest']])->assertOk()->assertJsonPath('objectives.0.activity.solved', true);
        $this->act(3, 'collect', ['key' => 'cell'])->assertOk();
        $this->assertSame(54321, $u->fresh()->apex_coins);
    }

    public function test_room_encounter_does_not_reveal_unearned_evidence(): void
    {
        $this->player(false);
        $this->postJson($this->url.'/start')->assertOk();
        $this->act(1, 'intro')->assertOk();
        $this->getJson($this->url.'/scene?chapter=1&part=encounter&key=arrival')->assertOk()->assertJsonPath('replay', true)->assertJsonCount(1, 'lines');
        $this->getJson($this->url.'/scene?chapter=8&part=encounter&key=oren')->assertUnprocessable();
        $this->postJson($this->url.'/visit', ['place' => 'farm'])->assertOk();
        $this->getJson($this->url.'/scene?chapter=1&part=encounter&key=empty_pen')->assertOk()->assertJsonPath('replay', false)->assertJsonPath('lines.0.speaker', 'Тесса');
        $this->act(1, 'collect', ['key' => 'arrival'])->assertUnprocessable();
    }

    public function test_ordered_activity_rejects_the_right_cards_in_the_wrong_order(): void
    {
        $u = $this->player();
        $this->postJson($this->url.'/start')->assertOk();
        DB::table('echo_adventures')->where('user_id', $u->id)->update(['chapter' => 9, 'intro_seen_at' => now(), 'quests' => '{"bran":2}', 'visits' => '["gear"]']);
        $this->postJson($this->url.'/side', ['quest' => 'bran', 'step' => 2])->assertUnprocessable();
        $this->postJson($this->url.'/activity', ['kind' => 'side', 'key' => 'bran', 'chapter' => 9, 'step' => 2, 'answers' => ['pulse', 'plate', 'cut']])->assertUnprocessable();
        $this->postJson($this->url.'/activity', ['kind' => 'side', 'key' => 'bran', 'chapter' => 9, 'step' => 2, 'answers' => ['cut', 'plate', 'pulse']])->assertOk();
        $this->postJson($this->url.'/side', ['quest' => 'bran', 'step' => 2])->assertOk();
        $this->assertSame(3, json_decode(DB::table('echo_adventures')->where('user_id', $u->id)->value('quests'), true)['bran']);
    }

    public function test_silence_epilogue_does_not_make_echo_speak_and_past_scenes_remain_accessible(): void
    {
        $this->reachFinal();
        $this->act(10, 'complete', ['ending' => 'silence', 'confirmation' => 'Я выбираю Час тишины'])->assertOk();
        $lines = $this->getJson($this->url.'/scene?chapter=10&part=epilogue')->assertOk()->json('lines');
        $this->assertNotContains('Эхо', array_column($lines, 'speaker'));
        $this->postJson($this->url.'/side', ['quest' => 'tessa', 'step' => 0])->assertUnprocessable();
        $this->getJson($this->url.'/scene?chapter=1&part=intro')->assertOk();
    }

    public function test_activity_retry_after_encounter_was_committed_is_safe(): void
    {
        $u = $this->player();
        $this->postJson($this->url.'/start')->assertOk();
        DB::table('echo_adventures')->where('user_id', $u->id)->update(['chapter' => 9, 'intro_seen_at' => now(), 'quests' => '{"bran":2}', 'visits' => '["gear"]']);
        $payload = ['kind' => 'side', 'key' => 'bran', 'chapter' => 9, 'step' => 2, 'answers' => ['cut', 'plate', 'pulse']];
        $this->postJson($this->url.'/activity', $payload)->assertOk();
        $this->postJson($this->url.'/side', ['quest' => 'bran', 'step' => 2])->assertOk();
        $this->postJson($this->url.'/activity', $payload)->assertOk();
        $this->postJson($this->url.'/side', ['quest' => 'bran', 'step' => 2])->assertOk();
        $this->assertSame(3, json_decode(DB::table('echo_adventures')->where('user_id', $u->id)->value('quests'), true)['bran']);
    }
}
