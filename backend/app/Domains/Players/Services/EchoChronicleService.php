<?php

namespace App\Domains\Players\Services;

use App\Domains\Users\Models\User;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\ValidationException;

final class EchoChronicleService
{
    public function stories(): array
    {
        return json_decode(file_get_contents(resource_path('story/echo-chronicle.json')), true, 512, JSON_THROW_ON_ERROR)['threads'];
    }

    public function state(User $user, ?object $row): array
    {
        if (! $row) {
            return [];
        }
        $decisions = json_decode($row->decisions, true);
        $runs = DB::table('echo_expeditions')->where('user_id', $user->id)->whereNotNull('completed_at')->get()->keyBy('mission');
        $out = [];
        foreach ($this->stories() as $key => $story) {
            $record = $decisions['thread_'.$key] ?? null;
            $run = $runs[$story['mission']] ?? null;
            $found = $run ? json_decode($run->state, true) : [];
            $unlocked = (int) $row->chapter >= $story['chapter'] && $run && count($found['notes'] ?? []) >= $story['notes'];
            $silent = $row->completed_at && $row->ending === 'silence';
            $available = ($unlocked && ! $silent) || $record;
            $chosen = $record ? collect($story['options'])->firstWhere('key', $record['choice']) : null;
            $out[] = ['key' => $key, 'title' => $story['title'], 'npc' => $story['npc'], 'portrait' => $story['portrait'], 'unlocked' => (bool) $available, 'can_choose' => (bool) ($unlocked && ! $silent && ! $record), 'hint' => $silent ? 'После Часа тишины доступны только ранее записанные встречи.' : 'Глава '.$story['chapter'].' · завершите маршрут «'.match ($story['mission']) {
                'mill' => 'Под мельницей','archive' => 'Свет в архиве','prison' => 'По другую сторону'
            }.'»'.($story['notes'] ? ' и найдите скрытые записи: '.$story['notes'].'/2.' : '.'),
                'premise' => $available ? $story['premise'] : null, 'lines' => $available ? $story['lines'] : [],
                'options' => $available ? array_map(fn ($o) => array_intersect_key($o, array_flip(['key', 'title', 'text'])), $story['options']) : [],
                'choice' => $record['choice'] ?? null, 'response' => $chosen ? $chosen['lines'] : [], 'world' => $chosen ? $chosen['world'] : null,
                'recollection' => (bool) $row->completed_at];
        }

        return $out;
    }

    public function choose(User $user, string $key, string $choice): void
    {
        DB::transaction(function () use ($user, $key, $choice) {
            $row = DB::table('echo_adventures')->where('user_id', $user->id)->lockForUpdate()->first();
            $story = $this->stories()[$key] ?? null;
            if (! $row || ! $story) {
                throw ValidationException::withMessages(['conversation' => 'Встреча не найдена.']);
            }
            $decisions = json_decode($row->decisions, true);
            $saved = $decisions['thread_'.$key] ?? null;
            if ($saved) {
                if ($saved['choice'] === $choice) {
                    return;
                }throw ValidationException::withMessages(['conversation' => 'Ответ уже сохранён. Можно пересмотреть встречу, но нельзя переписать принятое решение.']);
            }
            $public = collect($this->state($user, $row))->firstWhere('key', $key);
            if (! $public['can_choose'] || ! in_array($choice, array_column($story['options'], 'key'), true)) {
                throw ValidationException::withMessages(['conversation' => 'Сначала откройте эту встречу и выберите один из доступных ответов.']);
            }
            $decisions['thread_'.$key] = ['choice' => $choice, 'chapter' => min(10, (int) $row->chapter), 'after_final' => (bool) $row->completed_at, 'at' => now()->toIso8601String()];
            DB::table('echo_adventures')->where('user_id', $user->id)->update(['decisions' => json_encode($decisions, JSON_UNESCAPED_UNICODE), 'updated_at' => now()]);
        }, 3);
    }

    public function echoes(object $row, int $chapter, string $part, ?string $ending = null): array
    {
        if (! in_array($part, ['outro', 'epilogue'], true) || $ending === 'silence') {
            return [];
        }
        $decisions = json_decode($row->decisions, true);
        $lines = [];
        foreach ($this->stories() as $key => $story) {
            $record = $decisions['thread_'.$key] ?? null;
            if (! $record || $record['chapter'] > $chapter || ($part === 'outro' && $record['after_final'])) {
                continue;
            }
            // A remembered conversation does not rewrite earlier chapters.
            if ($chapter !== 10 && $chapter !== $story['chapter'] + 1) {
                continue;
            }
            $option = collect($story['options'])->firstWhere('key', $record['choice']);
            if ($option) {
                $lines[] = ['speaker' => $story['npc'] === 'Эхо' && $ending === 'departure' ? 'Письмо Эхо' : $story['npc'], 'text' => $option['echo']];
            }
        }

        return $lines;
    }
}
