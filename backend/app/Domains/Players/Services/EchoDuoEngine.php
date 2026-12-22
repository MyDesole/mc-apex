<?php

namespace App\Domains\Players\Services;

final class EchoDuoEngine
{
    public function initial(array $m): array
    {
        return ['player' => $m['spawn'], 'echo' => $m['duo']['spawn'], 'active' => 'player', 'gates' => [], 'lamp' => false, 'fragment' => false, 'notes' => [], 'turn' => 0, 'completed' => false, 'message' => $m['intro']];
    }

    private function near(array $a, array $b): bool
    {
        return abs($a[0] - $b[0]) + abs($a[1] - $b[1]) <= 1;
    }

    private function pass(array $m, array $s, array $p, string $actor): bool
    {
        $t = $p[0] < 0 || $p[1] < 0 ? '#' : ($m['map'][$p[1]][$p[0]] ?? '#');
        if ($t === '#') {
            return false;
        }
        foreach ($m['duo']['gates'] as $g) {
            if ($p === $g['at'] && ! in_array($g['id'], $s['gates'], true)) {
                return false;
            }
        }
        if ($t === 'C') {
            if ($actor !== 'echo') {
                return false;
            }
            if ($p === $m['duo']['powered_channel'] && $s['player'] !== $m['duo']['human_plate'] && ! in_array('east', $s['gates'], true)) {
                return false;
            }
        }

        return true;
    }

    public function simulate(array $m, array $s, array $commands): array
    {
        $s += $this->initial($m);
        $d = $m['duo'];
        $frames = [];
        foreach ($commands as $command) {
            if ($s['completed'] && $command !== 'explore') {
                break;
            }
            $s['message'] = '';
            $valid = true;
            if ($command === 'switch') {
                $s['active'] = $s['active'] === 'player' ? 'echo' : 'player';
                $s['message'] = $s['active'] === 'echo' ? 'Вы управляете Эхо. Он проходит в узкие каналы и читает следы памяти.' : 'Вы управляете собой. Только человек может поднять тяжёлый затвор.';
            } elseif (in_array($command, ['up', 'right', 'down', 'left'], true)) {
                [$dx, $dy] = match ($command) {
                    'up' => [0, -1], 'right' => [1, 0], 'down' => [0, 1], 'left' => [-1, 0]
                };
                $p = [$s[$s['active']][0] + $dx, $s[$s['active']][1] + $dy];
                if ($this->pass($m, $s, $p, $s['active'])) {
                    $s[$s['active']] = $p;
                } else {
                    $valid = false;
                    $s['message'] = ($m['map'][$p[1]][$p[0]] ?? '#') === 'C' ? 'Узкий канал пропускает только Эхо. Восточный канал питается от плиты человека.' : 'Путь закрыт. Найдите рычаг и парную плиту.';
                }
            } elseif ($command === 'interact') {
                if ($s['active'] !== 'player') {
                    $valid = false;
                    $s['message'] = 'Эхо удерживает плиты, но не может поднять тяжёлый рычаг. Переключитесь на человека.';
                } else {
                    $valid = false;
                    foreach ($d['gates'] as $g) {
                        if (! in_array($g['id'], $s['gates'], true) && $this->near($s['player'], $g['lever'])) {
                            if ($s['echo'] === $g['plate']) {
                                $s['gates'][] = $g['id'];
                                $s['message'] = $g['text'];
                                $valid = true;
                            } else {
                                $s['message'] = 'Рычаг упирается в защёлку. Эхо должен встать на связанную с ним звёздную плиту.';
                            }
                            break;
                        }
                    }
                    if ($this->near($s['player'], $d['console'])) {
                        if (count($s['gates']) === count($d['gates']) && $s['echo'] === $d['final_plate']) {
                            $s['lamp'] = true;
                            $valid = true;
                            $s['message'] = 'Эхо удерживает память дороги, вы замыкаете фонарь. На деревенской тропе впервые за много лет появляется постоянный свет.';
                        } else {
                            $s['message'] = 'Нужны оба затвора и Эхо на последней звёздной плите.';
                        }
                    }
                    if (! $valid && ! $s['message']) {
                        $s['message'] = 'Подойдите к рычагу или к пульту фонаря.';
                    }
                }
            } elseif ($command === 'rescue' || $command === 'explore') {
                $s['completed'] = false;
                $s['player'] = $m['spawn'];
                $s['echo'] = $d['spawn'];
                $s['active'] = 'player';
                $s['message'] = 'Вы снова вместе у входа. Открытые затворы и найденные записи сохранены.';
            } elseif ($command !== 'wait') {
                $valid = false;
                $s['message'] = 'Здесь действуют два напарника: переключение, шаг и взаимодействие. Память дороги уже открыта для Эхо.';
            }
            if ($valid) {
                $s['turn']++;
                foreach ($m['objects']['notes'] as $i => $p) {
                    if ($s['echo'] === $p && ! in_array($i, $s['notes'], true)) {
                        $s['notes'][] = $i;
                        $s['message'] = $m['note_texts'][$i];
                    }
                }
                if ($s['lamp'] && $s['player'] === $m['objects']['fragment']) {
                    $s['fragment'] = true;
                }
                if ($s['player'] === $m['objects']['exit']) {
                    if ($s['lamp'] && $s['fragment'] && $this->near($s['echo'], $s['player'])) {
                        $s['completed'] = true;
                        $s['message'] = $m['outro'];
                    } else {
                        $s['message'] = 'Зажгите фонарь, заберите пластинку рядом с пультом и приведите Эхо к выходу. Возвращаться нужно вместе.';
                    }
                }
            }
            $frames[] = $this->present($m, $s);
            if (! $valid || $s['message']) {
                break;
            }
        }

        return [$s, $frames];
    }

    public function present(array $m, array $s): array
    {
        $s += $this->initial($m);
        $s['tasks'] = [
            ['label' => 'Эхо: западный канал → плита I. Человек: рычаг I.', 'done' => in_array('west', $s['gates'], true)],
            ['label' => 'Человек: квадратная плита. Эхо: восточный канал → плита II. Затем человек: рычаг II.', 'done' => in_array('east', $s['gates'], true)],
            ['label' => 'Эхо: последняя плита. Человек: пульт фонаря.', 'done' => $s['lamp']],
            ['label' => 'Заберите пластинку и вернитесь к выходу вдвоём.', 'done' => $s['completed']],
        ];
        $s['blocked'] = [];
        for ($y = 0; $y < count($m['map']); $y++) {
            for ($x = 0; $x < strlen($m['map'][$y]); $x++) {
                if (! $this->pass($m, $s, [$x, $y], $s['active'])) {
                    $s['blocked'][] = [$x, $y];
                }
            }
        }

        return $s;
    }
}
