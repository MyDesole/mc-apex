<?php

namespace App\Domains\Players\Services;

use App\Domains\Players\Support\EchoStory;
use App\Domains\Shop\Models\ShopItem;
use App\Domains\Shop\Models\UserInventory;
use App\Domains\Users\Models\User;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\ValidationException;

final class EchoCampaignService
{
    public function state(User $user): array
    {
        $row = DB::table('echo_campaigns')->where('user_id', $user->id)->first();
        $proof = $this->proof($user);
        $chapter = (int) ($row?->chapter ?? 1);
        $evidence = json_decode($row?->evidence ?? '[]', true);
        $visits = json_decode($row?->visits ?? '[]', true);
        $chapters = EchoStory::chapters();
        $current = $chapters[min($chapter, 6)];
        $objectives = [];
        if ($row && ! $row->completed_at) {
            foreach ($current['evidence'] as $item) {
                $collected = in_array($item['key'], $evidence, true);
                $objectives[] = [
                    'key' => $item['key'], 'title' => $item['title'], 'hint' => $item['hint'], 'place' => $item['place'],
                    'ready' => $this->satisfied($item['requires'], $proof, $visits),
                    'collected' => $collected, 'text' => $collected ? $item['text'] : null,
                ];
            }
        }
        $journal = [];
        foreach ($chapters as $number => $data) {
            foreach ($data['evidence'] as $item) {
                if (in_array($item['key'], $evidence, true)) {
                    $journal[] = ['chapter' => $number, 'title' => $item['title'], 'text' => $item['text']];
                }
            }
        }

        return [
            'started' => (bool) $row, 'available' => $proof['expedition'],
            'chapter' => min($chapter, 6), 'completed' => (bool) $row?->completed_at,
            'intro_seen' => (bool) $row?->intro_seen_at,
            'title' => $current['title'], 'subtitle' => $current['subtitle'], 'art' => $current['art'],
            'seals' => max(0, 5 - min(5, $chapter - 2)), 'choice' => $row?->choice,
            'ready' => (bool) $row?->intro_seen_at && count($objectives) > 0 && collect($objectives)->every('collected'),
            'objectives' => $objectives, 'journal' => $journal,
            'chapters' => collect($chapters)->map(fn ($data, $number) => [
                'id' => $number, 'title' => $row && $number <= $chapter ? $data['title'] : "Глава {$number}",
                'unlocked' => (bool) $row && $number <= $chapter,
                'completed' => $number < $chapter,
            ])->values()->all(),
            'reward' => $row?->completed_at ? ['title' => 'Свидетель', 'badge' => 'След Эхо', 'page' => 'Последняя страница Миры'] : null,
        ];
    }

    public function start(User $user): array
    {
        if (! $this->proof($user)['expedition']) {
            $this->deny('Заберите награду хотя бы за одну завершённую экспедицию. Отозванные походы не считаются.');
        }
        DB::table('echo_campaigns')->insertOrIgnore([
            'user_id' => $user->id, 'chapter' => 1, 'evidence' => '[]', 'visits' => '[]',
            'created_at' => now(), 'updated_at' => now(),
        ]);

        return $this->state($user);
    }

    public function visit(User $user, string $place): array
    {
        if (! in_array($place, EchoStory::PLACES, true)) {
            $this->deny('Здесь нет сюжетной встречи.');
        }
        if (in_array($place, EchoStory::CITADEL, true) && ! $user->citadel_unlocked_at) {
            $this->deny('Сначала откройте Врата Цитадели.');
        }
        DB::transaction(function () use ($user, $place) {
            $row = DB::table('echo_campaigns')->where('user_id', $user->id)->lockForUpdate()->first();
            if (! $row || $row->completed_at || ! $row->intro_seen_at) {
                return;
            }
            // Visits are chapter-scoped conversations, not proof of winning a game.
            $visits = json_decode($row->visits, true);
            $visits[] = $place;
            DB::table('echo_campaigns')->where('user_id', $user->id)->update([
                'visits' => json_encode(array_values(array_unique($visits))), 'updated_at' => now(),
            ]);
        }, 3);

        return $this->state($user);
    }

    public function act(User $user, array $input): array
    {
        DB::transaction(function () use ($user, $input) {
            $row = DB::table('echo_campaigns')->where('user_id', $user->id)->lockForUpdate()->first();
            if (! $row) {
                $this->deny('Сначала познакомьтесь с Эхо.');
            }
            $chapter = (int) $input['chapter'];
            if ($chapter < (int) $row->chapter) {
                return; // Retried acknowledgment cannot advance the next chapter or pay twice.
            }
            if ($chapter !== (int) $row->chapter || $row->completed_at) {
                $this->deny('Эта глава ещё не открыта.');
            }
            $query = DB::table('echo_campaigns')->where('user_id', $user->id);
            if ($input['action'] === 'intro') {
                if (! $row->intro_seen_at) {
                    $query->update(['intro_seen_at' => now(), 'updated_at' => now()]);
                }

                return;
            }
            if (! $row->intro_seen_at) {
                $this->deny('Сначала посмотрите вступление главы.');
            }
            $data = EchoStory::chapters()[$chapter];
            $evidence = json_decode($row->evidence, true);
            if ($input['action'] === 'collect') {
                $item = collect($data['evidence'])->firstWhere('key', $input['key'] ?? '');
                if (! $item || ! $this->satisfied($item['requires'], $this->proof($user), json_decode($row->visits, true))) {
                    $this->deny('Для этой находки ещё не выполнено условие.');
                }
                $evidence[] = $item['key'];
                $query->update(['evidence' => json_encode(array_values(array_unique($evidence))), 'updated_at' => now()]);

                return;
            }
            foreach ($data['evidence'] as $item) {
                if (! in_array($item['key'], $evidence, true)) {
                    $this->deny('Сначала соберите все находки этой главы.');
                }
            }
            $choice = $row->choice;
            if ($chapter === 5) {
                $choice = $input['choice'] ?? null;
                if (! in_array($choice, ['renar', 'lika'], true)) {
                    $this->deny('Решите, кому доверить публикацию архива.');
                }
            }
            if ($chapter === 6) {
                $this->reward($user);
            }
            $query->update([
                'chapter' => $chapter + 1, 'intro_seen_at' => null, 'visits' => '[]', 'choice' => $choice,
                'completed_at' => $chapter === 6 ? now() : null, 'updated_at' => now(),
            ]);
        }, 3);

        return $this->state($user);
    }

    public function scene(User $user, int $chapter, string $part, ?string $choice): array
    {
        $state = $this->state($user);
        $row = DB::table('echo_campaigns')->where('user_id', $user->id)->first();
        if (! $row || $chapter > (int) $row->chapter || ($part === 'outro' && $chapter === (int) $row->chapter && ! $state['ready'])) {
            $this->deny('Эта сцена пока закрыта.');
        }
        if ($part === 'epilogue' && (! $row->completed_at || $chapter !== 6)) {
            $this->deny('Сначала завершите историю Эхо.');
        }
        $selected = $row->choice;
        if ($part === 'outro' && $chapter === 5 && (int) $row->chapter === 5) {
            if (! in_array($choice, ['renar', 'lika'], true)) {
                $this->deny('Сначала выберите, кому доверить архив.');
            }
            $selected = $choice;
        }

        return EchoStory::scene($chapter, $part, $selected);
    }

    private function proof(User $user): array
    {
        return [
            'expedition' => DB::table('pet_expeditions')->where('user_id', $user->id)->whereNotNull('claimed_at')->whereNull('recalled_at')->exists(),
            'dungeons' => DB::table('dungeon_runs')->where('user_id', $user->id)->where('status', 'cleared')->distinct()->pluck('dungeon')->all(),
            'miner' => DB::table('miner_runs')->where('user_id', $user->id)->where('status', 'finished')->where('coins', '>', 0)->exists(),
            'arena' => DB::table('pet_battles')->where('user_id', $user->id)->whereIn('status', ['won', 'lost'])->exists(),
        ];
    }

    private function satisfied(string $condition, array $proof, array $visits): bool
    {
        if (str_starts_with($condition, 'visit:')) {
            return in_array(substr($condition, 6), $visits, true);
        }
        if (str_starts_with($condition, 'dungeon:')) {
            return in_array(substr($condition, 8), $proof['dungeons'], true);
        }

        return (bool) ($proof[$condition] ?? false);
    }

    private function reward(User $user): void
    {
        User::whereKey($user->id)->lockForUpdate()->firstOrFail(['id']);
        foreach ([
            ['echo-witness-title', 'Титул «Свидетель»', 'profile_title', 'echo_witness', ['text' => 'Свидетель']],
            ['echo-footprint-badge', 'Значок «След Эхо»', 'badge', 'echo_footprint', ['icon' => 'footprints', 'color' => '#b6c8ed']],
        ] as [$slug, $name, $type, $effect, $metadata]) {
            $item = ShopItem::firstOrCreate(['slug' => $slug], [
                'name' => $name, 'description' => 'За завершение истории «Эхо: право помнить».',
                'type' => $type, 'effect_value' => $effect, 'rarity' => 'legendary', 'price' => 0,
                'is_active' => false, 'is_consumable' => false, 'is_repeatable' => false,
                'metadata' => $metadata + ['story_only' => true, 'non_transferable' => true],
            ]);
            UserInventory::firstOrCreate(['user_id' => $user->id, 'shop_item_id' => $item->id], [
                'quantity' => 1, 'acquired_at' => now(), 'paid_price' => 0,
            ]);
        }
    }

    private function deny(string $message): never
    {
        throw ValidationException::withMessages(['campaign' => $message]);
    }
}
