<?php

namespace Tests\Feature;

use App\Domains\Players\Services\EchoExpeditionService;
use App\Domains\Players\Services\EchoRuinsEngine;
use Tests\TestCase;

class EchoRuinsTest extends TestCase
{
    private function step(array $m, array &$s, string $cmd): void
    {
        [$s] = app(EchoRuinsEngine::class)->simulate($m, $s, [$cmd]);
    }

    private function path(array $m, array $s, array $target): ?array
    {
        $blocked = [];
        foreach ($m['ruins']['hazards'] as $h) {
            $blocked[implode(',', $h['at'])] = true;
        }
        foreach ($m['patrols'] as $route) {
            foreach ($route as $i => $p) {
                $n = $route[($i + 1) % count($route)];
                $d = [$n[0] <=> $p[0], $n[1] <=> $p[1]];
                for ($r = 0; $r <= 2; $r++) {
                    $blocked[implode(',', [$p[0] + $d[0] * $r, $p[1] + $d[1] * $r])] = true;
                }
            }
        }
        foreach ($m['ruins']['gates'] as $g) {
            if (! in_array($g['id'], $s['gates'], true)) {
                $blocked[implode(',', $g['at'])] = true;
            }
        }
        if ($s['crate']) {
            $blocked[implode(',', $s['crate'])] = true;
        }
        $queue = [[$s['player'], []]];
        $seen = [implode(',', $s['player']) => true];
        for ($i = 0; $i < count($queue); $i++) {
            [$p,$path] = $queue[$i];
            if ($p === $target) {
                return $path;
            }
            foreach (['up' => [0, -1], 'right' => [1, 0], 'down' => [0, 1], 'left' => [-1, 0]] as $cmd => [$dx,$dy]) {
                $at = [$p[0] + $dx, $p[1] + $dy];
                $key = implode(',', $at);
                $t = $at[0] < 0 || $at[1] < 0 ? '#' : ($m['map'][$at[1]][$at[0]] ?? '#');
                if (isset($seen[$key]) || isset($blocked[$key]) || $t === '#' || $t === '~' && $s['phase'] !== 'memory' || $t === '%' && $s['phase'] !== 'present' || $t === 'D' && ! $s['door']) {
                    continue;
                }
                $seen[$key] = true;
                $queue[] = [$at, [...$path, $cmd]];
            }
        }

        return null;
    }

    private function walk(array $m, array &$s, array $to): void
    {
        $path = $this->path($m, $s, $to);
        $this->assertNotNull($path, $m['key'].' no route to '.implode(',', $to));
        foreach ($path as $cmd) {
            $this->step($m, $s, $cmd);
        }
        $this->assertSame($to, $s['player'], $m['key'].' '.$s['message']);
    }

    private function interactAt(array $m, array &$s, array $at): void
    {
        foreach ([[0, 0], [-1, 0], [1, 0], [0, -1], [0, 1]] as [$dx,$dy]) {
            $to = [$at[0] + $dx, $at[1] + $dy];
            if ($this->path($m, $s, $to) !== null) {
                $this->walk($m, $s, $to);
                $this->step($m, $s, 'interact');

                return;
            }
        }
        $this->fail('No safe interaction point: '.$m['key'].' '.implode(',', $at));
    }

    public function test_every_new_location_is_solvable_with_real_moves_and_no_teleportation(): void
    {
        $engine = app(EchoRuinsEngine::class);
        $count = 0;
        foreach (app(EchoExpeditionService::class)->maps() as $m) {
            if (! isset($m['ruins']) || isset($m['guardian'])) {
                continue;
            }$count++;
            $s = $engine->initial($m);
            $flip = (int) substr($m['key'], -2) % 2 === 0;
            $pt = fn ($x, $y) => [$x, $flip ? 18 - $y : $y];
            $this->walk($m, $s, $pt(2, 5));
            $this->step($m, $s, 'right');
            $this->assertSame($pt(4, 5), $s['crate']);
            $this->walk($m, $s, $pt(6, 7));
            $this->step($m, $s, 'anchor');
            $this->assertContains('west', $s['gates']);
            $this->step($m, $s, 'anchor');
            $this->walk($m, $s, $pt(5, 11));
            $this->step($m, $s, 'shift');
            $this->walk($m, $s, $m['objects']['key']);
            $this->assertTrue($s['key']);
            foreach ($m['objects']['notes'] as $note) {
                $this->walk($m, $s, $note);
            }$this->assertCount(2, $s['notes']);
            $this->walk($m, $s, $pt(5, 11));
            $this->step($m, $s, 'shift');
            foreach ($m['ruins']['mirrors'] as $p) {
                $this->interactAt($m, $s, $p);
                if ($flip) {
                    $this->step($m, $s, 'interact');
                }
            }
            $ids = $m['ruins']['sequence'] ?: ['a'];
            foreach ($ids as $id) {
                $lever = collect($m['ruins']['levers'])->firstWhere('id', $id);
                $this->interactAt($m, $s, $lever['at']);
            }
            $this->assertContains('east', $s['gates'], $m['key'].' light or order not solved');
            $this->interactAt($m, $s, $m['ruins']['door']);
            $this->assertTrue($s['door']);
            foreach ($m['ruins']['fragments'] as $at) {
                $this->walk($m, $s, $at);
            }
            if ($m['ruins']['escort']) {
                $this->interactAt($m, $s, $m['ruins']['escort']);
            }
            $this->walk($m, $s, $m['objects']['exit']);
            $this->assertTrue($s['completed'], $m['key'].' '.$s['message']);
            $this->assertSame(3, $s['hearts']);
        }$this->assertSame(18, $count);
    }

    public function test_anchoring_limits_other_abilities_and_does_not_replace_the_counterweight(): void
    {
        $m = app(EchoExpeditionService::class)->maps()['ruins_01'];
        $e = app(EchoRuinsEngine::class);
        $s = $e->initial($m);
        $s['player'] = [6, 7];
        $this->step($m, $s, 'anchor');
        $this->assertNotContains('west', $s['gates']);
        $this->step($m, $s, 'shift');
        $this->assertSame('present', $s['phase']);
        $this->step($m, $s, 'pulse');
        $this->assertSame(-6, $s['pulse_at']);
        $this->step($m, $s, 'anchor');
        $this->assertNull($s['anchor']);
    }

    public function test_recovery_preserves_collected_evidence_and_latched_gates(): void
    {
        $m = app(EchoExpeditionService::class)->maps()['ruins_01'];
        $e = app(EchoRuinsEngine::class);
        $s = $e->initial($m);
        $s['gates'] = ['west'];
        $s['fragments'] = [0];
        $s['notes'] = [1];
        $s['checkpoint'] = [9, 10];
        $s['crate'] = [1, 1];
        $this->step($m, $s, 'rescue');
        $this->assertSame([9, 10], $s['player']);
        $this->assertSame([0], $s['fragments']);
        $this->assertSame([1], $s['notes']);
        $this->assertContains('west', $s['gates']);
        $this->assertSame($m['objects']['crate'], $s['crate']);
    }

    public function test_map_data_has_no_unreachable_objects_inside_walls(): void
    {
        foreach (app(EchoExpeditionService::class)->maps() as $m) {
            if (! isset($m['ruins']) || isset($m['guardian'])) {
                continue;
            }$points = [$m['spawn'], ...$m['objects']['notes'], $m['objects']['key'], $m['objects']['exit'], ...$m['ruins']['fragments'], ...$m['ruins']['checkpoints']];
            foreach ($points as [$x,$y]) {
                $this->assertNotSame('#', $m['map'][$y][$x], $m['key'].' object inside wall');
            }
        }
    }
}
