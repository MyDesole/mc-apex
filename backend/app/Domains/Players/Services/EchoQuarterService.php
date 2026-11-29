<?php

namespace App\Domains\Players\Services;

use App\Domains\Users\Models\User;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\ValidationException;

final class EchoQuarterService
{
    public function content(): array
    {
        return json_decode(file_get_contents(resource_path('story/echo-quarter.json')), true, 512, JSON_THROW_ON_ERROR);
    }

    public function discovery(?object $row): array
    {
        $a = json_decode($row?->activities ?? '[]', true);
        $e = json_decode($row?->evidence ?? '[]', true);
        $q = $a['quarter'] ?? [];
        $unlocked = (bool) ($q['opened'] ?? false) || ($row && (int) $row->chapter >= 5 && $row->ending !== 'silence' && in_array('letters', $e, true) && in_array('addresses', $e, true));
        if (! $unlocked) {
            return ['unlocked' => false];
        }
        $choice = $q['choice'] ?? null;

        return ['unlocked' => true, 'title' => 'Затопленный квартал', 'hint' => 'Почтовая отметка указывает на спуск у водохранилища.', 'completed' => (bool) $choice, 'record' => $choice ? $this->content()['outcomes'][$choice] : null];
    }

    private function access(?object $row): void
    {
        abort_unless($this->discovery($row)['unlocked'], 403, 'Вход ещё не найден. Продолжайте историю писем и старых адресов.');
    }

    public function initial(): array
    {
        return ['opened' => false, 'visited' => [], 'pipes' => array_fill(0, 9, 0), 'drained' => false, 'choice' => null, 'revision' => 0, 'request_id' => null, 'last_place' => null];
    }

    public function water(array $pipes): array
    {
        // Directions: north, east, south, west. Only genuine connected ports carry water.
        $types = ['L', 'I', 'L', 'L', 'L', 'L', 'L', 'I', 'L'];
        $ports = [];
        foreach ($types as $i => $type) {
            $base = $type === 'I' ? [0, 2] : [0, 1];
            $ports[$i] = array_map(fn ($p) => ($p + $pipes[$i]) % 4, $base);
        }
        if (! in_array(3, $ports[3], true)) {
            return ['cells' => [], 'reaches_exit' => false];
        }
        $queue = [3];
        $seen = [3];
        $reaches = false;
        for ($head = 0; $head < count($queue); $head++) {
            $cell = $queue[$head];
            $x = $cell % 3;
            $y = intdiv($cell, 3);
            foreach ($ports[$cell] as $dir) {
                if ($cell === 5 && $dir === 1) {
                    $reaches = true;
                }
                [$dx,$dy] = [[0, -1], [1, 0], [0, 1], [-1, 0]][$dir];
                $nx = $x + $dx;
                $ny = $y + $dy;
                if ($nx < 0 || $nx > 2 || $ny < 0 || $ny > 2) {
                    continue;
                }
                $next = $ny * 3 + $nx;
                if (in_array(($dir + 2) % 4, $ports[$next], true) && ! in_array($next, $seen, true)) {
                    $seen[] = $next;
                    $queue[] = $next;
                }
            }
        }

        return ['cells' => $seen, 'reaches_exit' => $reaches];
    }

    private function present(array $q, ?string $place = null): array
    {
        $data = $this->content();
        $out = ['title' => $data['title'], 'intro' => $data['intro'], 'revision' => $q['revision'], 'visited' => $q['visited'], 'pipes' => $q['pipes'], 'water' => $this->water($q['pipes']), 'drained' => $q['drained'], 'choice' => $q['choice'], 'outcome' => $q['choice'] ? $data['outcomes'][$q['choice']] : null, 'can_decide' => $q['drained'] && count($q['visited']) === count($data['places']), 'places' => [], 'scene' => null];
        foreach ($data['places'] as $key => $p) {
            $locked = ($p['needs_water'] ?? false) && ! $q['drained'];
            $out['places'][] = ['key' => $key, 'title' => $p['title'], 'x' => $p['x'], 'y' => $p['y'], 'locked' => $locked, 'visited' => in_array($key, $q['visited'], true)];
            if ($place === $key && ! $locked) {
                $out['scene'] = ['key' => $key, 'title' => $p['title'], 'lines' => array_map(fn ($r) => ['speaker' => $r[0], 'text' => $r[1]], $p['lines'])];
            }
        }

        return $out;
    }

    public function state(User $user): array
    {
        $row = DB::table('echo_adventures')->where('user_id', $user->id)->first();
        $this->access($row);
        $a = json_decode($row->activities, true);

        return $this->present(($a['quarter'] ?? []) + $this->initial());
    }

    public function act(User $user, array $input): array
    {
        return DB::transaction(function () use ($user, $input) {
            $row = DB::table('echo_adventures')->where('user_id', $user->id)->lockForUpdate()->first();
            $this->access($row);
            $a = json_decode($row->activities, true);
            $q = ($a['quarter'] ?? []) + $this->initial();
            if ($q['request_id'] === $input['request_id']) {
                return $this->present($q, $q['last_place']);
            }
            abort_unless($q['revision'] === $input['revision'], 409, 'Квартал изменился в другой вкладке. Обновите карту.');
            $fail = fn ($s) => throw ValidationException::withMessages(['quarter' => $s]);
            $place = null;
            if ($input['action'] === 'visit') {
                $place = $input['place'] ?? '';
                $p = $this->content()['places'][$place] ?? null;
                if (! $p) {
                    $fail('Такого места здесь нет.');
                }
                if (($p['needs_water'] ?? false) && ! $q['drained']) {
                    $fail('Мостик ещё под водой. Сначала восстановите водоотвод в насосной.');
                }
                if (! in_array($place, $q['visited'], true)) {
                    $q['visited'][] = $place;
                }
            } elseif ($input['action'] === 'turn') {
                if ($q['drained']) {
                    $fail('Насос уже работает, водоотвод закреплён.');
                }
                if (! in_array('pump', $q['visited'], true)) {
                    $fail('Сначала войдите в насосную.');
                }
                $cell = $input['cell'] ?? -1;
                if (! is_int($cell) || $cell < 0 || $cell > 8) {
                    $fail('Выберите одну из девяти секций.');
                }
                $q['pipes'][$cell] = ($q['pipes'][$cell] + 1) % 4;
                $place = 'pump';
            } elseif ($input['action'] === 'pump') {
                if (! in_array('pump', $q['visited'], true) || ! $this->water($q['pipes'])['reaches_exit']) {
                    $fail('Вода не доходит до восточного выпуска. Поверните секции, чтобы соединить вход и выход.');
                }
                $q['drained'] = true;
                $place = 'pump';
            } elseif ($input['action'] === 'choose') {
                $choice = $input['choice'] ?? '';
                if (! isset($this->content()['outcomes'][$choice])) {
                    $fail('Выберите направление света.');
                }
                if (! $q['drained'] || count($q['visited']) !== count($this->content()['places'])) {
                    $fail('Сперва осмотрите все пять мест и восстановите водоотвод.');
                }
                if ($q['choice'] && $q['choice'] !== $choice) {
                    $fail('Решение уже записано. Его можно пересмотреть в журнале, но не заменить другим.');
                }
                $q['choice'] = $choice;
                $place = 'bell';
            }
            $q['opened'] = true;
            $q['revision']++;
            $q['request_id'] = $input['request_id'];
            $q['last_place'] = $place;
            $a['quarter'] = $q;
            DB::table('echo_adventures')->where('user_id', $user->id)->update(['activities' => json_encode($a, JSON_UNESCAPED_UNICODE), 'updated_at' => now()]);

            return $this->present($q,$place);
        }, 3);
    }
}
