<?php

namespace App\Domains\Players\Services;

final class EchoRuinsEngine
{
    public function initial(array $m): array
    {
        return ['player' => $m['spawn'], 'phase' => 'present', 'crate' => $m['objects']['crate'], 'mirror' => 0, 'mirrors' => [], 'gate' => false, 'door' => false, 'key' => false, 'fragment' => false, 'fragments' => [], 'notes' => [], 'seen' => [], 'turn' => 0, 'patrol_tick' => 0, 'hearts' => 3, 'pulse_at' => -6, 'frozen_until' => 0, 'completed' => false, 'message' => $m['intro'], 'gates' => [], 'switches' => [], 'anchor' => null, 'escort' => null, 'checkpoint' => $m['spawn'], 'sequence' => [], 'shortcut' => false, 'guardian' => isset($m['guardian']) ? app(EchoGuardianEncounter::class)->initial() : null];
    }

    private function tile(array $m, array $p): string
    {
        return $p[0] < 0 || $p[1] < 0 ? '#' : ($m['map'][$p[1]][$p[0]] ?? '#');
    }

    private function near(array $a, array $b): bool
    {
        return abs($a[0] - $b[0]) + abs($a[1] - $b[1]) <= 1;
    }

    private function pass(array $m, array $s, array $p): bool
    {
        $t = $this->tile($m, $p);
        if (isset($m['guardian']) && $p === $m['guardian']['at'] && ! app(EchoGuardianEncounter::class)->done($s)) {
            return false;
        }
        if (($m['ruins']['shortcut'] ?? null) === $p && count($s['notes']) < 2) {
            return false;
        }
        if ($t === '#' || ($t === '~' && $s['phase'] !== 'memory') || ($t === '%' && $s['phase'] !== 'present')) {
            return false;
        }
        foreach ($m['ruins']['gates'] as $g) {
            if ($g['at'] === $p && ! in_array($g['id'], $s['gates'], true)) {
                return false;
            }
        }

        return $t !== 'D' || $s['door'];
    }

    private function reveal(array $m, array &$s, int $r = 4): void
    {
        for ($y = max(0, $s['player'][1] - $r); $y <= min(count($m['map']) - 1, $s['player'][1] + $r); $y++) {
            for ($x = max(0, $s['player'][0] - $r); $x <= min(strlen($m['map'][0]) - 1, $s['player'][0] + $r); $x++) {
                if (abs($x - $s['player'][0]) + abs($y - $s['player'][1]) <= $r) {
                    $s['seen'][] = "$x,$y";
                }
            }
        }
        $s['seen'] = array_values(array_unique($s['seen']));
    }

    private function beam(array $m, array $s): array
    {
        $p = $m['ruins']['source'];
        $d = $m['ruins']['direction'];
        $ray = [];
        $seen = [];
        for ($n = 0; $n < 150; $n++) {
            $p = [$p[0] + $d[0], $p[1] + $d[1]];
            $key = implode(',', [...$p, ...$d]);
            if (isset($seen[$key]) || $this->tile($m, $p) === '#' || $p === $s['crate']) {
                break;
            }$seen[$key] = true;
            $ray[] = $p;
            if (in_array($p, $m['ruins']['mirrors'], true)) {
                $d = ($s['mirrors'][implode(',', $p)] ?? 0) === 0 ? [-$d[1], -$d[0]] : [$d[1], $d[0]];
            }
            if ($p === $m['ruins']['receiver']) {
                break;
            }
        }

        return $ray;
    }

    private function updateGates(array $m, array &$s): void
    {
        foreach ($m['ruins']['gates'] as $g) {
            $ready = ! isset($g['companion']) || $s['anchor'] === $g['companion'];
            foreach ($g['plates'] ?? [] as $p) {
                $ready = $ready && ($p === $s['crate'] || $p === $s['anchor'] || $p === $s['player']);
            }
            foreach ($g['switches'] ?? [] as $id) {
                $ready = $ready && in_array($id, $s['switches'], true);
            }
            if ($g['light'] ?? false) {
                $ready = $ready && in_array($m['ruins']['receiver'], $this->beam($m, $s), true);
            }
            if ($g['sequence'] ?? false) {
                $ready = $ready && $s['sequence'] === $m['ruins']['sequence'];
            }
            if ($ready && ! in_array($g['id'], $s['gates'], true)) {
                $s['gates'][] = $g['id'];
                $s['message'] = 'Сработал фиксатор: проход останется открыт. Эхо можно позвать обратно.';
            }
        }$s['gate'] = in_array('west', $s['gates'], true);
    }

    private function guards(array $m, array $s): array
    {
        return array_map(function ($route) use ($s) {
            $i = $s['patrol_tick'] % count($route);
            $p = $route[$i];
            $n = $route[($i + 1) % count($route)];

            return ['position' => $p, 'direction' => [$n[0] <=> $p[0], $n[1] <=> $p[1]]];
        }, $m['patrols']);
    }

    private function hurt(array $m, array &$s, string $text): void
    {
        $s['hearts'] = $s['hearts'] <= 1 ? 3 : $s['hearts'] - 1;
        $s['player'] = $s['checkpoint'];
        $s['phase'] = 'present';
        $s['anchor'] = null;
        $s['escort'] = null;
        $s['message'] = $text.' Вы вернулись к последнему фонарю. Находки и открытые фиксаторы сохранены.';
    }

    private function tick(array $m, array &$s, array $before): void
    {
        $s['turn']++;
        if ($s['turn'] >= $s['frozen_until']) {
            $s['patrol_tick']++;
        }
        if ($s['escort'] !== null && $before !== $s['player'] && $this->near($s['escort'], $before) && $this->pass($m, $s, $before)) {
            $s['escort'] = $before;
        }
        foreach ($m['ruins']['hazards'] as $h) {
            if ($h['at'] === $s['player'] && ($s['turn'] + $h['offset']) % 6 < 3) {
                $this->hurt($m, $s, 'Импульс контура задел вас.');
                $this->reveal($m, $s);

                return;
            }
        }
        if ($s['turn'] >= $s['frozen_until']) {
            foreach ($this->guards($m, $s) as $g) {
                for ($i = 0; $i <= 2; $i++) {
                    $p = [$g['position'][0] + $g['direction'][0] * $i, $g['position'][1] + $g['direction'][1] * $i];
                    if (! $this->pass($m, $s, $p)) {
                        break;
                    }
                    if ($p === $s['player']) {
                        $this->hurt($m, $s, 'Страж заметил движение.');
                        $this->reveal($m, $s);

                        return;
                    }
                }
            }
        }
        foreach ($m['ruins']['checkpoints'] as $p) {
            if ($p === $s['player'] && $p !== $s['checkpoint']) {
                $s['checkpoint'] = $p;
                $s['hearts'] = 3;
                $s['message'] = 'Фонарь зажжён. Здесь сохранена точка возвращения.';
            }
        }
        if (($m['ruins']['shortcut'] ?? null) === $s['player']) {
            $s['shortcut'] = true;
            $s['message'] = 'Эхо подтвердил старый путь. Вы обошли световой затвор по тропе памяти.';
        }
        if (isset($m['guardian'])) {
            app(EchoGuardianEncounter::class)->tick($m, $s, function ($text) use ($m, &$s) {
                $this->hurt($m, $s, $text);
            });
        }
        $o = $m['objects'];
        if (! $s['key'] && ! $s['door'] && $o['key'] === $s['player']) {
            $s['key'] = true;
            $s['message'] = 'Найден служебный ключ. Он открывает верхнюю комнату восточного зала.';
        }
        foreach ($m['ruins']['fragments'] as $i => $p) {
            if ($p === $s['player'] && ! in_array($i, $s['fragments'], true)) {
                $s['fragments'][] = $i;
                $s['message'] = $m['ruins']['findings'][$i];
            }
        }
        $s['fragment'] = count($s['fragments']) === count($m['ruins']['fragments']);
        foreach ($o['notes'] as $i => $p) {
            if ($p === $s['player'] && $s['phase'] === 'memory' && ! in_array($i, $s['notes'], true)) {
                $s['notes'][] = $i;
                $s['message'] = $m['note_texts'][$i];
            }
        }
        if ($o['exit'] === $s['player'] && $s['fragment'] && (! isset($m['guardian']) || app(EchoGuardianEncounter::class)->done($s)) && (! $m['ruins']['escort'] || $s['escort'] !== null && $this->near($s['escort'], $s['player']))) {
            $s['completed'] = true;
            $s['message'] = $m['outro'];
        }
        $this->reveal($m, $s);
    }

    public function simulate(array $m, array $s, array $commands): array
    {
        $s = $s + $this->initial($m);
        $frames = [];
        foreach ($commands as $cmd) {
            if ($s['completed'] && $cmd !== 'explore') {
                break;
            }
            $before = $s['player'];
            $valid = true;
            $s['message'] = '';
            $special = app(EchoGuardianEncounter::class)->command($m, $s, $cmd, fn ($p) => $this->pass($m, $s, $p));
            if ($special !== null) {
                $valid = $special;
            } elseif (in_array($cmd, ['up', 'right', 'down', 'left'], true)) {
                [$dx,$dy] = match ($cmd) {
                    'up' => [0, -1],'right' => [1, 0],'down' => [0, 1],'left' => [-1, 0]
                };
                $p = [$before[0] + $dx, $before[1] + $dy];
                if (! $this->pass($m, $s, $p)) {
                    $valid = false;
                    $s['message'] = 'Проход закрыт. Осмотрите схему затвора или смените слой мира.';
                } elseif ($p === $s['crate']) {
                    $next = [$p[0] + $dx, $p[1] + $dy];
                    if ($s['phase'] !== 'present' || ! $this->pass($m, $s, $next) || $next === $s['anchor'] || in_array($this->tile($m, $next), ['~', '%', 'm', 's', 'r', 'D', 'G', 'H'], true)) {
                        $valid = false;
                        $s['message'] = 'Противовес нужно толкать в настоящем на свободный пол.';
                    } else {
                        $s['crate'] = $next;
                        $s['player'] = $p;
                    }
                } else {
                    $s['player'] = $p;
                }
            } elseif ($cmd === 'anchor') {
                if ($s['anchor'] !== null) {
                    $s['anchor'] = null;
                    $s['message'] = 'Эхо снова рядом. Память и пульс доступны.';
                } elseif ($s['phase'] !== 'present') {
                    $valid = false;
                    $s['message'] = 'Эхо может удерживать плиту только в настоящем.';
                } else {
                    $s['anchor'] = $s['player'];
                    if (isset($m['guardian'])) {
                        $s['guardian']['anchor_pulse'] = true;
                    }
                    $s['message'] = 'Эхо остаётся на этой клетке. Он удерживает плиту, но не может помогать с памятью и пульсом. Нажмите R, чтобы позвать его.';
                }
            } elseif ($cmd === 'shift') {
                if ($s['anchor'] !== null || in_array($this->tile($m, $before), ['~', '%'], true)) {
                    $valid = false;
                    $s['message'] = 'Позовите Эхо и встаньте на обычный пол перед сменой слоя.';
                } else {
                    $s['phase'] = $s['phase'] === 'present' ? 'memory' : 'present';
                    $s['message'] = $s['phase'] === 'memory' ? 'Исчезнувшие мосты и записи проявились. Материальные перегородки стали непроходимы.' : 'Вы в настоящем.';
                }
            } elseif ($cmd === 'pulse') {
                if ($s['anchor'] !== null || $s['turn'] - $s['pulse_at'] < 6) {
                    $valid = false;
                    $s['message'] = 'Эхо должен быть рядом, а пульс — восстановиться.';
                } else {
                    $s['pulse_at'] = $s['turn'];
                    $s['frozen_until'] = $s['turn'] + 4;
                    $this->reveal($m, $s, 7);
                    $s['message'] = 'Пульс раскрыл область и остановил стражей на три хода.';
                }
            } elseif ($cmd === 'interact') {
                $valid = false;
                foreach ($m['ruins']['mirrors'] as $p) {
                    if ($this->near($before, $p)) {
                        $key = implode(',', $p);
                        $s['mirrors'][$key] = 1 - ($s['mirrors'][$key] ?? 0);
                        $valid = true;
                        $s['message'] = 'Зеркало повёрнуто. Проследите за лучом.';
                        break;
                    }
                }
                if (! $valid) {
                    foreach ($m['ruins']['levers'] as $lever) {
                        if ($this->near($before, $lever['at'])) {
                            $valid = true;
                            $id = $lever['id'];
                            if (! in_array($id, $s['switches'], true)) {
                                $s['switches'][] = $id;
                            }
                            if (in_array($id, $m['ruins']['sequence'], true)) {
                                $trial = [...$s['sequence'], $id];
                                $s['sequence'] = array_slice($m['ruins']['sequence'], 0, count($trial)) === $trial ? $trial : [];
                                $s['message'] = $s['sequence'] === $m['ruins']['sequence'] ? 'Порядок подтверждён.' : 'Звон рычага. Верный порядок отмечен на плане в памяти.';
                            } else {
                                $s['message'] = 'Рычаг закреплён. Механизм останется включён.';
                            }break;
                        }
                    }
                }
                if (! $valid && $this->near($before, $m['ruins']['door']) && ! $s['door']) {
                    $valid = $s['key'];
                    if ($valid) {
                        $s['door'] = true;
                        $s['key'] = false;
                        $s['message'] = 'Служебная дверь открыта.';
                    } else {
                        $s['message'] = 'Нужен ключ за мостом памяти в западном крыле.';
                    }
                }
                if (! $valid && $m['ruins']['escort'] && $this->near($before, $s['escort'] ?? $m['ruins']['escort'])) {
                    $s['escort'] = $s['escort'] ?? $m['ruins']['escort'];
                    $valid = true;
                    $s['message'] = 'Проводник идёт за вами. Держитесь рядом и приведите его к выходу вместе с находками.';
                }
                if (! $valid && $s['message'] === '') {
                    $s['message'] = 'Подойдите к зеркалу, рычагу, двери или проводнику.';
                }
            } elseif ($cmd === 'rescue' || $cmd === 'explore') {
                $s['player'] = $s['checkpoint'];
                $s['phase'] = 'present';
                $s['crate'] = $m['objects']['crate'];
                $s['mirrors'] = [];
                $s['anchor'] = null;
                $s['escort'] = null;
                $s['hearts'] = 3;
                $s['sequence'] = [];
                $s['completed'] = false;
                if (isset($m['guardian']) && ! app(EchoGuardianEncounter::class)->done($s)) {
                    $s['guardian']['mode'] = 'dormant';
                    $s['guardian']['warning'] = [];
                    $s['guardian']['exposed'] = 0;
                }
                $s['message'] = 'Вы у фонаря. Противовес возвращён на место; находки, рычаги и фиксаторы сохранены.';
            } elseif ($cmd !== 'wait') {
                $valid = false;
            }
            $this->updateGates($m, $s);
            if ($valid) {
                $this->tick($m, $s, $before);
            }
            $frames[] = $this->present($m, $s);
            if (! $valid || $s['message'] !== '') {
                break;
            }
        }

        return [$s, $frames];
    }

    public function present(array $m, array $s): array
    {
        $s = $s + $this->initial($m);
        $this->reveal($m, $s);
        $s['patrols'] = $this->guards($m, $s);
        $s['beam'] = $this->beam($m, $s);
        $s['pulse_ready'] = max(0, 6 - ($s['turn'] - $s['pulse_at']));
        $s['blocked'] = array_values(array_map(fn ($g) => $g['at'], array_filter($m['ruins']['gates'], fn ($g) => ! in_array($g['id'], $s['gates'], true))));
        if (isset($m['ruins']['shortcut']) && count($s['notes']) < 2) {
            $s['blocked'][] = $m['ruins']['shortcut'];
        }
        if (isset($m['guardian'])) {
            $s['guardian'] = app(EchoGuardianEncounter::class)->view($m, $s);
            if (! app(EchoGuardianEncounter::class)->done($s)) {
                $s['blocked'][] = $m['guardian']['at'];
            }
        }
        $s['hazards'] = array_map(fn ($h) => ['at' => $h['at'], 'active' => ($s['turn'] + $h['offset']) % 6 < 3, 'next' => ($s['turn'] + 1 + $h['offset']) % 6 < 3], $m['ruins']['hazards']);
        $s['tasks'] = [['label' => 'Открыть западный фиксатор', 'done' => in_array('west', $s['gates'], true)], ['label' => 'Достать ключ за мостом памяти', 'done' => $s['key'] || $s['door']], ['label' => 'Восточный затвор или тропа памяти', 'done' => in_array('east', $s['gates'], true) || $s['shortcut']], ['label' => 'Открыть служебную комнату', 'done' => $s['door']], ['label' => 'Собрать фрагменты: '.count($s['fragments']).'/'.count($m['ruins']['fragments']), 'done' => $s['fragment']]];
        if ($m['ruins']['escort']) {
            $s['tasks'][] = ['label' => 'Привести проводника к выходу', 'done' => $s['completed']];
        }

        if (isset($m['guardian'])) {
            $s['tasks'] = [['label' => 'Пройти на площадку поста', 'done' => $s['guardian']['awakened']], ['label' => 'Остановить Смотрителя: бой или восстановление', 'done' => app(EchoGuardianEncounter::class)->done($s)], ['label' => 'Забрать журнал поста', 'done' => $s['fragment']]];
        }

        return $s;
    }
}
