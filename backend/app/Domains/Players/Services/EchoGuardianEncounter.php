<?php

namespace App\Domains\Players\Services;

final class EchoGuardianEncounter
{
    public function initial(): array
    {
        return ['hp' => 3, 'mode' => 'dormant', 'warning' => [], 'windup' => 0, 'exposed' => 0, 'cycle' => 0, 'ward_until' => -1, 'ward_ready' => 0, 'dodge_ready' => 0, 'resonators' => [], 'anchor_used' => [], 'anchor_pulse' => false, 'outcome' => null, 'awakened' => false];
    }

    public function done(array $s): bool
    {
        return ($s['guardian']['outcome'] ?? null) !== null;
    }

    private function distance(array $a, array $b): int
    {
        return abs($a[0] - $b[0]) + abs($a[1] - $b[1]);
    }

    private function inside(array $m, array $p): bool
    {
        [$x1,$y1,$x2,$y2] = $m['guardian']['arena'];

        return $p[0] >= $x1 && $p[0] <= $x2 && $p[1] >= $y1 && $p[1] <= $y2;
    }

    private function sight(array $m, array $a, array $b): bool
    {
        [$x,$y] = $a;
        $dx = abs($b[0] - $x);
        $dy = abs($b[1] - $y);
        $sx = $x < $b[0] ? 1 : -1;
        $sy = $y < $b[1] ? 1 : -1;
        $err = $dx - $dy;
        for ($n = 0; $n < 100; $n++) {
            if ([$x, $y] !== $a && ($m['map'][$y][$x] ?? '#') === '#') {
                return false;
            }
            if ([$x, $y] === $b) {
                return true;
            }$e = 2 * $err;
            if ($e > -$dy) {
                $err -= $dy;
                $x += $sx;
            }if ($e < $dx) {
                $err += $dx;
                $y += $sy;
            }
        }

return false;
    }

    private function prepare(array $m, array &$s): void
    {
        $b = &$s['guardian'];
        $b['mode'] = 'charging';
        $b['windup'] = 2;
        $b['cycle']++;
        $b['warning'] = [];
        [$x1,$y1,$x2,$y2] = $m['guardian']['arena'];
        for ($y = $y1; $y <= $y2; $y++) {
            for ($x = $x1; $x <= $x2; $x++) {
                $p = [$x, $y];
                $danger = match ($b['hp']) {
                    3 => $y === $s['player'][1],2 => $y === $s['player'][1] || $x === $s['player'][0],default => ($x + $y) % 2 === $b['cycle'] % 2
                };
                if ($danger && ($m['map'][$y][$x] ?? '#') !== '#' && $this->sight($m, $m['guardian']['at'], $p)) {
                    $b['warning'][] = $p;
                }
            }
        }
        $s['message'] = 'Смотритель готовит удар. Подсвеченные клетки опасны через два хода. Уйдите с линии или приготовьте защиту.';
    }

    private function finish(array &$s, string $outcome): void
    {
        $b = &$s['guardian'];
        $b['outcome'] = $outcome;
        $b['mode'] = 'stopped';
        $b['warning'] = [];
        $b['windup'] = 0;
        $b['exposed'] = 0;
        $s['message'] = $outcome === 'restored' ? 'Служебный протокол восстановлен. Смотритель перестал считать всех оставшихся нарушителями и открыл журнал поста.' : 'Боевой контур отключён. Смотритель больше не атакует. Журнал доступен, но служебная память осталась повреждена.';
    }

    public function command(array $m, array &$s, string $cmd, callable $pass): ?bool
    {
        if (! isset($m['guardian'])) {
            return null;
        }$s['guardian'] = ($s['guardian'] ?? []) + $this->initial();
        $b = &$s['guardian'];
        $at = $m['guardian']['at'];
        if ($cmd === 'interact') {
            foreach ($m['guardian']['resonators'] as $i => $p) {
                if ($this->distance($s['player'], $p) <= 1) {
                    if ($this->done($s)) {
                        $s['message'] = 'Резонаторы больше не нужны: пост уже остановлен.';

                        return false;
                    }
                    if ($s['phase'] !== 'memory') {
                        $s['message'] = 'Схема резонатора видна только в памяти. Переключите слой рядом с ним.';

                        return false;
                    }
                    if (! in_array($i, $b['resonators'], true)) {
                        $b['resonators'][] = $i;
                    }$s['message'] = 'Резонатор подтверждён: '.count($b['resonators']).'/3. После проверки всех трёх попросите Эхо удержать служебную плиту.';

                    return true;
                }
            }
            if ($this->distance($s['player'], $at) <= 1 && ! $this->done($s)) {
                if (count($b['resonators']) === 3 && $s['anchor'] === $m['guardian']['plate'] && $s['phase'] === 'present') {
                    $this->finish($s, 'restored');

                    return true;
                }
                $s['message'] = 'Для восстановления нужны три резонатора в памяти и Эхо на служебной плите. Для боя дождитесь открытой защиты и используйте T.';

                return false;
            }

return null;
        }
        if (! in_array($cmd, ['strike', 'ward', 'dodge'], true)) {
            return null;
        }
        if ($this->done($s) || ! $this->inside($m, $s['player'])) {
            $s['message'] = 'Эта способность нужна на площадке Смотрителя.';

            return false;
        }
        if ($cmd === 'strike') {
            if ($this->distance($s['player'], $at) > 1 || $s['phase'] !== 'present') {
                $s['message'] = 'Подойдите к Смотрителю вплотную в настоящем.';

                return false;
            }
            if ($b['exposed'] <= 0) {
                $s['message'] = 'Защита закрыта. Вы потратили ход, но кольцо не повреждено.';

                return true;
            }
            $b['hp']--;
            $b['exposed'] = 0;
            if ($b['hp'] <= 0) {
                $this->finish($s, 'disabled');
            } else {
                $b['mode'] = 'waiting';
                $b['warning'] = [];
                $s['message'] = 'Защитное кольцо выведено из строя. Смотритель меняет рисунок атаки.';
            }

            return true;
        }
        if ($cmd === 'ward') {
            if ($s['turn'] < $b['ward_ready']) {
                $s['message'] = 'Защита ещё не восстановилась.';

                return false;
            }
            $b['ward_until'] = $s['turn'] + 1;
            $b['ward_ready'] = $s['turn'] + 3;
            $s['message'] = 'Вы готовы отразить один удар на этом ходу.';

            return true;
        }
        if ($s['turn'] < $b['dodge_ready']) {
            $s['message'] = 'Уворот ещё не восстановился.';

            return false;
        }
        $choices = [];
        foreach ([[0, -1], [1, 0], [0, 1], [-1, 0]] as [$dx,$dy]) {
            $middle = [$s['player'][0] + $dx, $s['player'][1] + $dy];
            $to = [$s['player'][0] + 2 * $dx, $s['player'][1] + 2 * $dy];
            if (! $pass($middle) || ! $pass($to) || $middle === $s['crate'] || $to === $s['crate'] || ! $this->inside($m, $to) || in_array($to, $b['warning'], true)) {
                continue;
            }
            $choices[] = ['at' => $to, 'score' => $this->distance($to, $at)];
        }
        if (! $choices) {
            $s['message'] = 'Нет безопасного места для уворота. Сделайте обычный шаг в свободную клетку.';

            return false;
        }
        usort($choices, fn ($a, $c) => $c['score'] <=> $a['score']);
        $s['player'] = $choices[0]['at'];
        $b['dodge_ready'] = $s['turn'] + 3;
        $s['message'] = 'Вы ушли с линии удара.';

        return true;
    }

    public function tick(array $m, array &$s, callable $hurt): void
    {
        if (! isset($m['guardian'])) {
            return;
        }$s['guardian'] = ($s['guardian'] ?? []) + $this->initial();
        $b = &$s['guardian'];
        if ($this->done($s)) {
            return;
        }
        if (! $this->inside($m, $s['player'])) {
            $b['mode'] = 'dormant';
            $b['warning'] = [];
            $b['anchor_pulse'] = false;

            return;
        }
        $b['awakened'] = true;
        if ($b['anchor_pulse']) {
            $b['anchor_pulse'] = false;
            if ($s['anchor'] === $m['guardian']['plate'] && ! in_array($b['hp'], $b['anchor_used'], true)) {
                $b['anchor_used'][] = $b['hp'];
                $b['mode'] = 'exposed';
                $b['exposed'] = 3;
                $b['warning'] = [];
                $s['message'] = 'Эхо удерживает служебную плиту. Защита Смотрителя открыта на три хода.';

                return;
            }
        }
        if ($b['mode'] === 'dormant' || $b['mode'] === 'waiting') {
            $this->prepare($m, $s);

            return;
        }
        if ($b['mode'] === 'exposed') {
            $b['exposed']--;
            if ($b['exposed'] <= 0) {
                $this->prepare($m, $s);
            }

return;
        }
        if ($s['turn'] < $s['frozen_until']) {
            return;
        }
        $b['windup']--;
        if ($b['windup'] > 0) {
            return;
        }
        $hit = in_array($s['player'], $b['warning'], true);
        $blocked = $b['ward_until'] >= $s['turn'];
        $b['warning'] = [];
        $b['mode'] = 'exposed';
        $b['exposed'] = 3;
        if ($hit && ! $blocked) {
            $hurt('Удар Смотрителя задел вас.');
            $b['mode'] = 'dormant';
            $b['exposed'] = 0;
            $s['message'] .= ' Повреждённые кольца и проверенные резонаторы сохранены.';
        } else {
            $s['message'] = $blocked && $hit ? 'Вы отразили удар. Защита Смотрителя открыта на три хода.' : 'Удар прошёл мимо. Защита Смотрителя открыта на три хода.';
        }
    }

    public function view(array $m, array $s): ?array
    {
        if (! isset($m['guardian'])) {
            return null;
        }$b = ($s['guardian'] ?? []) + $this->initial();
        $p = $s['player'];

        return array_merge($b, ['name' => $m['guardian']['name'], 'at' => $m['guardian']['at'], 'pattern' => match ($b['hp']) {
            3 => 'Полоса контроля',2 => 'Перекрёстный луч',default => 'Резонансная сетка'
        }, 'can_strike' => ! $this->done($s) && $b['exposed'] > 0 && $this->distance($p, $m['guardian']['at']) <= 1 && $s['phase'] === 'present', 'can_restore' => ! $this->done($s) && count($b['resonators']) === 3 && $s['anchor'] === $m['guardian']['plate'] && $this->distance($p, $m['guardian']['at']) <= 1 && $s['phase'] === 'present', 'inside' => $this->inside($m, $p), 'ward_cooldown' => max(0,$b['ward_ready'] - $s['turn']), 'dodge_cooldown' => max(0,$b['dodge_ready'] - $s['turn'])]);
    }
}
