<?php

namespace App\Domains\Players\Services;

use App\Domains\Users\Models\User;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\ValidationException;

final class EchoExpeditionService
{
    public function maps(): array
    {
        return json_decode(file_get_contents(resource_path('story/echo-expeditions.json')), true, 512, JSON_THROW_ON_ERROR);
    }

    private function deny(string $text): never
    {
        throw ValidationException::withMessages(['expedition' => $text]);
    }

    private function access(User $user): void
    {
        if (! DB::table('echo_adventures')->where('user_id', $user->id)->exists()) {
            $this->deny('Сначала познакомьтесь с Эхо в начале истории.');
        }
    }

    public function index(User $user): array
    {
        $this->access($user);
        $rows = DB::table('echo_expeditions')->where('user_id', $user->id)->get()->keyBy('mission');
        $story = DB::table('echo_adventures')->where('user_id', $user->id)->first();
        $chapter = (int) $story->chapter;
        $previous = true;
        $list = [];
        foreach ($this->maps() as $key => $m) {
            $done = (bool) ($rows[$key]->completed_at ?? false);
            $prior = isset($m['prerequisite']) ? (bool) ($rows[$m['prerequisite']]->completed_at ?? false) : $previous;
            $list[] = ['key' => $key, 'title' => $m['title'], 'art' => $m['art'], 'intro' => $m['intro'], 'unlocked' => $prior && $chapter >= ($m['unlock_chapter'] ?? 1) && (! isset($m['duo']) || ! in_array($story->ending, ['departure', 'silence', 'keeper'], true)), 'act' => $m['act'] ?? 'Первые находки', 'chapter' => $m['unlock_chapter'] ?? 1, 'completed' => $done, 'started' => isset($rows[$key])];
            if (! isset($m['prerequisite'])) {
                $previous = $done;
            }
        }

        return ['missions' => $list];
    }

    private function initial(array $m): array
    {
        if (isset($m['duo'])) {
            return app(EchoDuoEngine::class)->initial($m);
        }
        if (isset($m['ruins'])) {
            return app(EchoRuinsEngine::class)->initial($m);
        }

        return ['player' => $m['spawn'], 'phase' => 'present', 'crate' => $m['objects']['crate'] ?? null, 'mirror' => 0, 'gate' => false, 'door' => false, 'key' => false, 'fragment' => false, 'notes' => [], 'seen' => [], 'turn' => 0, 'patrol_tick' => 0, 'hearts' => 3, 'pulse_at' => -6, 'frozen_until' => 0, 'completed' => false, 'message' => $m['intro']];
    }

    public function open(User $user, string $key): array
    {
        $this->access($user);
        $maps = $this->maps();
        if (! isset($maps[$key])) {
            $this->deny('Такого маршрута нет.');
        }
        if ((int) DB::table('echo_adventures')->where('user_id', $user->id)->value('chapter') < ($maps[$key]['unlock_chapter'] ?? 1)) {
            $this->deny('Этот маршрут откроется в главе '.$maps[$key]['unlock_chapter'].'.');
        }
        if (isset($maps[$key]['duo']) && in_array(DB::table('echo_adventures')->where('user_id', $user->id)->value('ending'), ['departure', 'silence', 'keeper'], true)) {
            $this->deny('Совместный путь доступен, пока Эхо может путешествовать рядом с вами. Этот финал сохранён; его последствия не отменяются.');
        }
        $keys = array_keys($maps);
        $i = array_search($key, $keys, true);
        $prerequisite = $maps[$key]['prerequisite'] ?? ($i > 0 ? $keys[$i - 1] : null);
        if ($prerequisite && ! DB::table('echo_expeditions')->where('user_id', $user->id)->where('mission', $prerequisite)->whereNotNull('completed_at')->exists()) {
            $this->deny('Сначала завершите предыдущую вылазку.');
        }
        DB::table('echo_expeditions')->insertOrIgnore(['user_id' => $user->id, 'mission' => $key, 'state' => json_encode($this->initial($maps[$key]), JSON_UNESCAPED_UNICODE), 'created_at' => now(), 'updated_at' => now()]);
        $row = DB::table('echo_expeditions')->where('user_id', $user->id)->where('mission', $key)->first();
        $s = json_decode($row->state, true);
        if (! isset($maps[$key]['ruins']) && ! isset($maps[$key]['duo'])) {
            $this->reveal($s, 4);
        }

        return $this->present($maps[$key], $s, $row->revision);
    }

    private function tile(array $m, array $p): string
    {
        return $p[0] < 0 || $p[1] < 0 ? '#' : ($m['map'][$p[1]][$p[0]] ?? '#');
    }

    private function pass(array $m, array $s, array $p): bool
    {
        $t = $this->tile($m, $p);

        return $t !== '#' && ($t !== '~' || $s['phase'] === 'memory') && ($t !== 'G' || $s['gate']) && ($t !== 'D' || $s['door']);
    }

    private function reveal(array &$s, int $radius): void
    {
        for ($y = max(0, $s['player'][1] - $radius); $y <= min(12, $s['player'][1] + $radius); $y++) {
            for ($x = max(0, $s['player'][0] - $radius); $x <= min(18, $s['player'][0] + $radius); $x++) {
                if (abs($x - $s['player'][0]) + abs($y - $s['player'][1]) <= $radius) {
                    $s['seen'][] = "$x,$y";
                }
            }
        }
        $s['seen'] = array_values(array_unique($s['seen']));
    }

    public function beam(array $m, array $s): array
    {
        if (! $m['mirror']) {
            return [];
        }
        $p = [2, 2];
        $d = [1, 0];
        $ray = [];
        for ($i = 0; $i < 45; $i++) {
            $p = [$p[0] + $d[0], $p[1] + $d[1]];
            $t = $this->tile($m, $p);
            if ($t === '#' || $p === $s['crate']) {
                break;
            }
            $ray[] = $p;
            if ($t === 'r') {
                break;
            }
            if ($t === 'm') {
                $d = $s['mirror'] === 0 ? [-$d[1], -$d[0]] : [$d[1], $d[0]];
            }
        }

        return $ray;
    }

    private function gate(array $m, array &$s): void
    {
        $s['gate'] = (! $m['plate'] || $s['crate'] === [6, 6]) && (! $m['mirror'] || in_array([6, 4], $this->beam($m, $s), true));
    }

    private function patrols(array $m, array $s): array
    {
        $turn = $s['patrol_tick'] ?? 0;

        return array_map(function ($route) use ($turn) {
            $i = $turn % count($route);
            $p = $route[$i];
            $n = $route[($i + 1) % count($route)];

            return ['position' => $p, 'direction' => [$n[0] <=> $p[0], $n[1] <=> $p[1]]];
        }, $m['patrols']);
    }

    private function tick(array $m, array &$s): void
    {
        $s['turn']++;
        if ($s['turn'] >= $s['frozen_until']) {
            $s['patrol_tick'] = ($s['patrol_tick'] ?? 0) + 1;
        }
        if ($s['turn'] >= $s['frozen_until']) {
            foreach ($this->patrols($m, $s) as $guard) {
                $p = $guard['position'];
                $d = $guard['direction'];
                for ($i = 0; $i <= 2; $i++) {
                    $at = [$p[0] + $d[0] * $i, $p[1] + $d[1] * $i];
                    if (! $this->pass($m, $s, $at)) {
                        break;
                    }
                    if ($at === $s['player']) {
                        $s['hearts']--;
                        $s['player'] = $m['spawn'];
                        $s['phase'] = 'present';
                        $s['message'] = $s['hearts'] > 0 ? 'Страж заметил вас. Эхо вернул вас ко входу. Находки сохранены.' : 'Эхо укрыл вас у входа. Силы восстановлены; можно попробовать другой путь.';
                        if ($s['hearts'] <= 0) {
                            $s['hearts'] = 3;
                        }
                        $this->reveal($s, 3);

                        return;
                    }
                }
            }
        }
        $p = $s['player'];
        $o = $m['objects'];
        if (! $s['door'] && $p === $o['key']) {
            $s['key'] = true;
            $s['message'] = 'Найден ключ от внутреннего прохода.';
        }
        if ($p === $o['fragment'] && ! $s['fragment']) {
            $s['fragment'] = true;
            $s['message'] = 'Пластинка памяти найдена. Теперь вернитесь к выходу внизу справа.';
        }
        foreach ($o['notes'] as $i => $at) {
            if ($p === $at && $s['phase'] === 'memory' && ! in_array($i, $s['notes'], true)) {
                $s['notes'][] = $i;
                $s['message'] = $m['note_texts'][$i];
            }
        }
        if ($p === $o['exit'] && $s['fragment']) {
            $s['completed'] = true;
            $s['message'] = $m['outro'];
        }
        $this->reveal($s, 3);
    }

    public function simulate(array $m, array $s, array $commands): array
    {
        if (isset($m['duo'])) {
            return app(EchoDuoEngine::class)->simulate($m, $s, $commands);
        }
        if (isset($m['ruins'])) {
            return app(EchoRuinsEngine::class)->simulate($m, $s, $commands);
        }
        $frames = [];
        foreach ($commands as $cmd) {
            if ($s['completed'] && $cmd !== 'explore') {
                break;
            }
            $s['message'] = '';
            $valid = true;
            if (in_array($cmd, ['up', 'right', 'down', 'left'], true)) {
                [$dx,$dy] = match ($cmd) {
                    'up' => [0, -1],'right' => [1, 0],'down' => [0, 1],'left' => [-1, 0]
                };
                $p = [$s['player'][0] + $dx, $s['player'][1] + $dy];
                if (! $this->pass($m, $s, $p)) {
                    $s['message'] = 'Проход закрыт. Найдите другой путь или включите память.';
                    $valid = false;
                } elseif ($p === $s['crate']) {
                    $next = [$p[0] + $dx, $p[1] + $dy];
                    if ($s['phase'] !== 'present' || ! $this->pass($m, $s, $next) || in_array($this->tile($m, $next), ['~', 'm', 's', 'r', 'G', 'D'], true)) {
                        $s['message'] = 'Этот противовес можно сдвинуть только в настоящем, на свободный пол.';
                        $valid = false;
                    } else {
                        $s['crate'] = $next;
                        $s['player'] = $p;
                    }
                } else {
                    $s['player'] = $p;
                }
            } elseif ($cmd === 'explore') {
                $s['completed'] = false;
                $s['player'] = $m['spawn'];
                $s['phase'] = 'present';
                $s['message'] = 'Можно вернуться за скрытыми записями. Завершение маршрута уже сохранено.';
            } elseif ($cmd === 'rescue') {
                $s['player'] = $m['spawn'];
                $s['phase'] = 'present';
                $s['crate'] = $m['objects']['crate'] ?? null;
                $s['mirror'] = 0;
                $s['hearts'] = 3;
                $s['message'] = 'Вы вернулись ко входу. Механизмы восстановлены, ключ, пластинка и записи сохранены.';
            } elseif ($cmd === 'shift') {
                if ($this->tile($m, $s['player']) === '~') {
                    $valid = false;
                    $s['message'] = 'Сначала сойдите с моста памяти на твёрдую землю.';
                } else {
                    $s['phase'] = $s['phase'] === 'present' ? 'memory' : 'present';
                    $s['message'] = $s['phase'] === 'memory' ? 'Память открывает исчезнувшие мосты и записи. Противовесы здесь неподвижны.' : 'Вы вернулись в настоящее.';
                }
            } elseif ($cmd === 'interact') {
                $near = fn ($p) => abs($p[0] - $s['player'][0]) + abs($p[1] - $s['player'][1]) <= 1;
                if ($m['mirror'] && $near([6, 2])) {
                    $s['mirror'] = 1 - $s['mirror'];
                    $s['message'] = 'Вы повернули зеркало. Проследите за лучом.';
                } elseif ($near([12, 6]) && ! $s['door']) {
                    if ($s['key']) {
                        $s['door'] = true;
                        $s['key'] = false;
                        $s['message'] = 'Ключ подошёл. Внутренний проход открыт.';
                    } else {
                        $valid = false;
                        $s['message'] = 'Нужен ключ. Взгляните за исчезнувший мост на юго-западе.';
                    }
                } else {
                    $valid = false;
                    $s['message'] = 'Подойдите к зеркалу или запертой двери. Находки подбираются при приближении.';
                }
            } elseif ($cmd === 'pulse') {
                if ($s['turn'] - $s['pulse_at'] < 6) {
                    $valid = false;
                    $s['message'] = 'Пульс восстановится через '.(6 - ($s['turn'] - $s['pulse_at'])).' ходов.';
                } else {
                    $s['pulse_at'] = $s['turn'];
                    $s['frozen_until'] = $s['turn'] + 4;
                    $this->reveal($s, 6);
                    $s['message'] = 'Пульс Эхо: область раскрыта, стражи остановлены на три хода.';
                }
            } elseif ($cmd !== 'wait') {
                $valid = false;
            }
            $this->gate($m, $s);
            if ($valid) {
                $this->tick($m, $s);
            }
            $frames[] = $this->present($m, $s, 0, false)['state'];
            if (! $valid || $s['message'] !== '') {
                break;
            }
        }

        return [$s, $frames];
    }

    private function present(array $m, array $s, int $revision, bool $withMap = true): array
    {
        if (isset($m['duo'])) {
            return ['mission' => $withMap ? $m : null, 'state' => app(EchoDuoEngine::class)->present($m, $s), 'revision' => $revision];
        }
        if (isset($m['ruins'])) {
            return ['mission' => $withMap ? $m : null, 'state' => app(EchoRuinsEngine::class)->present($m, $s), 'revision' => $revision];
        }
        $s['patrols'] = $this->patrols($m, $s);
        $s['beam'] = $this->beam($m, $s);
        $s['pulse_ready'] = max(0, 6 - ($s['turn'] - $s['pulse_at']));

        return ['mission' => $withMap ? $m : null, 'state' => $s, 'revision' => $revision];
    }

    public function command(User $user, string $key, int $revision, string $requestId, array $commands): array
    {
        $this->access($user);

        return DB::transaction(function () use ($user, $key, $revision, $requestId, $commands) {
            $row = DB::table('echo_expeditions')->where('user_id', $user->id)->where('mission', $key)->lockForUpdate()->first();
            if (! $row) {
                $this->deny('Сначала откройте маршрут.');
            }
            $m = $this->maps()[$key];
            if (isset($m['duo']) && in_array(DB::table('echo_adventures')->where('user_id', $user->id)->value('ending'), ['departure', 'silence', 'keeper'], true)) {
                $this->deny('Эхо сейчас не может путешествовать рядом. Последствия финала сохранены.');
            }
            $s = json_decode($row->state, true);
            if ($row->request_id === $requestId) {
                return $this->present($m, $s, $row->revision) + ['frames' => []];
            }
            if ($row->revision !== $revision) {
                abort(409, 'Маршрут изменился в другой вкладке. Обновите вылазку.');
            }
            [$s,$frames] = $this->simulate($m, $s, $commands);
            DB::table('echo_expeditions')->where('id', $row->id)->update(['state' => json_encode($s, JSON_UNESCAPED_UNICODE), 'revision' => $revision + 1, 'request_id' => $requestId, 'completed_at' => $row->completed_at ?? ($s['completed'] ? now() : null), 'updated_at' => now()]);

            return $this->present($m, $s, $revision + 1) + ['frames' => $frames];
        });
    }
}
