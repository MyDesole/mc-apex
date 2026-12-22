<?php

namespace App\Domains\Moderation\Services;

use App\Support\GameDay;
use Carbon\CarbonImmutable;
use Illuminate\Database\Query\Builder;
use Illuminate\Support\Facades\DB;

final class ProjectReportService
{
    public const PERIODS = [
        'week' => 'Неделя',
        'month' => 'Месяц',
        'half-year' => 'Полгода',
        'all' => 'Всё время',
    ];

    public const METHODS = ['queue' => 'Из очереди', 'manual' => 'Вручную', 'unknown' => 'Не зафиксировано'];

    public const MODES = ['pvp' => 'PvP', 'bedwars' => 'BedWars'];

    public const STATUSES = [
        'pending' => 'Ожидает', 'in_progress' => 'В работе', 'completed' => 'Завершена', 'cancelled' => 'Отменена',
    ];

    private const ACTIVITIES = [
        ['Общение', 'Сообщения в мессенджере', 'messages', 'user_id', 'created_at'],
        ['Общение', 'Темы форума', 'forum_topics', 'author_id', 'created_at'],
        ['Общение', 'Ответы на форуме', 'forum_replies', 'author_id', 'created_at'],
        ['Соревнования', 'Заявки на тир-тест', 'tier_tests', 'user_id', 'created_at'],
        ['Соревнования', 'Подтверждённые записи по бриджу', 'user_bridge_techniques', 'user_id', 'reviewed_at', ['status' => 'confirmed']],
        ['Соревнования', 'Записи участников турниров', 'tournament_participants', 'user_id', 'created_at'],
        ['Соревнования', 'Участия в клановых войнах', 'clan_war_participants', 'user_id', 'joined_at'],
        ['Кланы', 'Новые кланы', 'clans', 'leader_id', 'created_at'],
        ['Кланы', 'Отметки в кланах', 'clan_checkins', 'user_id', 'created_at'],
        ['Мир APEX', 'Уход за питомцами', 'pet_interactions', 'actor_id', 'created_at'],
        ['Мир APEX', 'Бои питомцев начаты', 'pet_battles', 'user_id', 'created_at'],
        ['Мир APEX', 'Экспедиции питомцев начаты', 'pet_expeditions', 'user_id', 'created_at'],
        ['Мир APEX', 'Завершённые попытки в шахте', 'miner_runs', 'user_id', 'finished_at'],
        ['Профиль и магазин', 'Открытия кейсов', 'case_openings', 'user_id', 'created_at'],
        ['Профиль и магазин', 'Полученные достижения', 'user_achievements', 'user_id', 'earned_at'],
    ];

    private const COIN_SOURCES = [
        'achievement' => 'Достижения', 'admin' => 'Операции администрации',
        'bundle_royalty' => 'Роялти за наборы', 'case' => 'Кейсы', 'clan_cosmetic' => 'Оформление кланов',
        'clan_create' => 'Создание кланов', 'clan_fee' => 'Взносы в кланы', 'clan_thaw' => 'Разморозка кланов',
        'clan_treasury' => 'Клановая казна', 'daily_bonus' => 'Ежедневный бонус',
        'dungeon_wipe' => 'Штрафы в подземельях', 'gift_in' => 'Подарки получены',
        'gift_out' => 'Подарки отправлены', 'other' => 'Прочие операции', 'purchase' => 'Покупки',
        'referral' => 'Рефералы', 'tester_payout' => 'Выплаты тестерам', 'tier_test' => 'Награды за тир-тест',
    ];

    public function generate(string $period, bool $fullTests = false): array
    {
        $now = CarbonImmutable::now(GameDay::TIMEZONE);
        $today = $now->startOfDay();
        $start = match ($period) {
            'week' => $today->subDays(6),
            'month' => $today->subDays(29),
            'half-year' => $today->subMonthsNoOverflow(6)->addDay(),
            default => CarbonImmutable::parse(DB::table('users')->min('created_at') ?? $now->utc(), 'UTC')
                ->setTimezone(GameDay::TIMEZONE)->startOfDay(),
        };
        $from = $start->utc();
        $end = $now->utc();

        $users = $this->between(DB::table('users'), 'created_at', $from, $end);
        $tests = $this->tests($from, $end, $fullTests);
        $wallet = $this->wallet($from, $end);
        $usage = $this->usage($from, $end);
        $trackingFirst = DB::table('site_activity_days')->min('day');
        $visits = DB::table('site_activity_days')->whereBetween('day', [$start->toDateString(), $today->toDateString()]);
        $visitors = $trackingFirst ? (clone $visits)->distinct()->count('user_id') : null;
        $activityByDay = (clone $visits)->selectRaw('day AS bucket, COUNT(*) AS volume')->groupBy('day')->pluck('volume', 'bucket');

        $registrations = $this->daily($users, 'created_at');
        $requests = $this->daily($this->between(DB::table('tier_tests'), 'created_at', $from, $end), 'created_at');
        $completed = $this->daily($this->completedTests($from, $end), 'completed_at');
        $coinDays = $this->coinByDay($from, $end);
        $days = $start->diffInDays($today);
        $interval = $days < 31 ? 'day' : ($days < 210 ? 'week' : 'month');

        return [
            'period' => [
                'key' => $period, 'label' => self::PERIODS[$period], 'from' => $start->toDateString(),
                'to' => $today->toDateString(), 'generated' => $now->toIso8601String(), 'interval' => $interval,
            ],
            'audience' => [
                'registrations' => (int) $registrations->sum(),
                'registered_all' => DB::table('users')->count(),
                'email_verified_now' => (clone $users)->whereNotNull('email_verified_at')->count(),
                'accounts_with_last_seen' => $this->between(DB::table('users'), 'last_seen_at', $from, $end)->count(),
                'tracked_visitors' => $visitors, 'tracking_since' => $trackingFirst,
                'new_players_tested' => (clone $users)->whereExists(
                    $this->completedTests($from, $end)->selectRaw('1')->whereColumn('tier_tests.user_id', 'users.id'),
                )->count(),
            ],
            'tests' => $tests,
            'economy' => $wallet,
            'activity' => $usage,
            'series' => $this->series($start, $today, $interval, $trackingFirst, [
                'registrations' => $registrations, 'requests' => $requests, 'completed' => $completed,
                'active' => $activityByDay, 'coins' => $coinDays,
            ]),
        ];
    }

    private function between(Builder $query, string $column, CarbonImmutable $from, CarbonImmutable $end): Builder
    {
        return $query->where($column, '>=', $from)->where($column, '<', $end);
    }

    private function daySql(string $column): string
    {
        return DB::getDriverName() === 'sqlite'
            ? "DATE({$column}, '+3 hours')"
            : "DATE(DATE_ADD({$column}, INTERVAL 3 HOUR))";
    }

    private function daily(Builder $query, string $column)
    {
        $day = $this->daySql($column);

        return (clone $query)->selectRaw("{$day} AS bucket, COUNT(*) AS volume")
            ->groupByRaw($day)->pluck('volume', 'bucket');
    }

    private function completedTests(CarbonImmutable $from, CarbonImmutable $end): Builder
    {
        return $this->between(DB::table('tier_tests')->where('tier_tests.status', 'completed'), 'tier_tests.completed_at', $from, $end);
    }

    private function tests(CarbonImmutable $from, CarbonImmutable $end, bool $full): array
    {
        $done = $this->completedTests($from, $end);
        $requested = $this->between(DB::table('tier_tests'), 'created_at', $from, $end);
        $events = DB::table('tier_test_events')->whereIn('action', ['completed', 'conducted_manually'])
            ->whereIn('tier_test_id', (clone $done)->select('id'))
            ->selectRaw("tier_test_id, MAX(CASE WHEN action = 'conducted_manually' THEN 2 ELSE 1 END) AS method")
            ->groupBy('tier_test_id');
        $joined = (clone $done)->leftJoin('users AS tester', 'tester.id', '=', 'tier_tests.tester_id')
            ->leftJoinSub($events, 'audit', 'audit.tier_test_id', '=', 'tier_tests.id');
        $method = "CASE WHEN audit.method = 2 THEN 'manual' WHEN audit.method = 1 OR claimed_at IS NOT NULL THEN 'queue' ELSE 'unknown' END";
        $groups = (clone $joined)
            ->selectRaw("tier_tests.tester_id, tester.username AS tester, mode, {$method} AS method, COUNT(*) AS count")
            ->groupBy('tier_tests.tester_id', 'tester.username', 'mode')->groupByRaw($method)->orderByDesc('count')->get();
        $rows = (clone $joined)->leftJoin('users AS player', 'player.id', '=', 'tier_tests.user_id')
            ->select(['tier_tests.id', 'tester.username AS tester', 'player.username AS player', 'mode',
                'result_tier', 'result_score', 'completed_at', 'tier_tests.created_at', 'claimed_at', 'servers'])
            ->selectRaw("{$method} AS method")
            ->orderByDesc('completed_at')->orderByDesc('tier_tests.id')
            ->when(! $full, fn ($q) => $q->limit(20))->get()->map(function ($test) {
                $test->servers = $test->servers ? json_decode($test->servers, true) : [];
                $test->completed_at = CarbonImmutable::parse($test->completed_at, 'UTC')->setTimezone(GameDay::TIMEZONE)->format('d.m.Y H:i');
                $test->score = $test->result_score === null ? null : round((float) $test->result_score, 1);

                return $test;
            });

        $minutes = DB::getDriverName() === 'sqlite'
            ? '(unixepoch(claimed_at) - unixepoch(created_at)) / 60.0'
            : 'TIMESTAMPDIFF(SECOND, created_at, claimed_at) / 60.0';
        $wait = (clone $done)->whereNotNull('claimed_at')->whereColumn('claimed_at', '>=', 'created_at')
            ->selectRaw("AVG({$minutes}) AS average")->first()->average;

        return [
            'requested' => (clone $requested)->count(),
            'requested_by_status' => (clone $requested)->selectRaw('status, COUNT(*) AS volume')->groupBy('status')->pluck('volume', 'status'),
            'completed' => (clone $done)->count(),
            'players' => (clone $done)->distinct()->count('user_id'),
            'average_wait_minutes' => $wait === null ? null : (int) round((float) $wait),
            'pending_now' => DB::table('tier_tests')->where('status', 'pending')->count(),
            'in_progress_now' => DB::table('tier_tests')->where('status', 'in_progress')->count(),
            'results' => (clone $done)->whereNotNull('result_tier')->selectRaw('result_tier, COUNT(*) AS volume')
                ->groupBy('result_tier')->pluck('volume', 'result_tier'),
            'by_tester' => $groups,
            'register' => $rows,
        ];
    }

    private function wallet(CarbonImmutable $from, CarbonImmutable $end): array
    {
        $ledger = $this->between(DB::table('coin_transactions'), 'created_at', $from, $end);
        $sources = (clone $ledger)->selectRaw('source, COUNT(*) AS count, SUM(CASE WHEN amount > 0 THEN amount ELSE 0 END) AS credits, SUM(CASE WHEN amount < 0 THEN -amount ELSE 0 END) AS debits')
            ->groupBy('source')->get()->map(fn ($row) => [
                'source' => $row->source, 'label' => self::COIN_SOURCES[$row->source] ?? $row->source,
                'count' => (int) $row->count, 'credits' => (int) $row->credits, 'debits' => (int) $row->debits,
            ])->sortByDesc(fn ($row) => $row['credits'] + $row['debits'])->values();

        $earnings = $this->between(DB::table('tester_earnings'), 'created_at', $from, $end);
        $payouts = $this->between(DB::table('tester_payouts')->where('status', 'paid'), 'decided_at', $from, $end);
        $credits = $sources->sum('credits');
        $debits = $sources->sum('debits');
        $giftOut = (int) (clone $ledger)->where('source', 'gift_out')->count();

        return [
            'credits' => $credits, 'debits' => $debits, 'net' => $credits - $debits,
            'transactions' => $sources->sum('count'), 'wallets_used' => (clone $ledger)->distinct()->count('user_id'),
            'balance_now' => (int) DB::table('users')->sum('apex_coins'),
            'holders_now' => DB::table('users')->where('apex_coins', '>', 0)->count(),
            'gifts' => $giftOut, 'sources' => $sources,
            'tester_earned' => $this->moneyTotals($earnings), 'tester_paid' => $this->moneyTotals($payouts),
            'tester_pending_now' => $this->moneyTotals(DB::table('tester_payouts')->where('status', 'pending')),
        ];
    }

    private function moneyTotals(Builder $query): array
    {
        $row = $query->selectRaw('COUNT(*) AS count, COALESCE(SUM(rub), 0) AS rub, COALESCE(SUM(coins), 0) AS coins')->first();

        return ['count' => (int) $row->count, 'rub' => (int) $row->rub, 'coins' => (int) $row->coins];
    }

    private function coinByDay(CarbonImmutable $from, CarbonImmutable $end)
    {
        $day = $this->daySql('created_at');

        return $this->between(DB::table('coin_transactions'), 'created_at', $from, $end)
            ->selectRaw("{$day} AS bucket, SUM(CASE WHEN amount > 0 THEN amount ELSE 0 END) AS credits, SUM(CASE WHEN amount < 0 THEN -amount ELSE 0 END) AS debits")
            ->groupByRaw($day)->get()->keyBy('bucket');
    }

    private function usage(CarbonImmutable $from, CarbonImmutable $end): array
    {
        $sourceQueries = [];
        $features = [];
        foreach (self::ACTIVITIES as $source) {
            [$group, $label, $table, $actor, $date] = $source;
            $query = $this->between(DB::table($table)->where($source[5] ?? []), $date, $from, $end);
            $counts = (clone $query)->selectRaw("COUNT(*) AS events, COUNT(DISTINCT {$actor}) AS people")->first();
            $features[] = ['group' => $group, 'label' => $label, 'events' => (int) $counts->events, 'people' => (int) $counts->people];
            if ($counts->people) {
                $sourceQueries[] = $query->whereNotNull($actor)->select("{$actor} AS person")->distinct();
            }
        }

        $actors = 0;
        if ($sourceQueries !== []) {
            $union = array_shift($sourceQueries);
            foreach ($sourceQueries as $source) {
                $union->unionAll($source);
            }
            $actors = DB::query()->fromSub($union, 'activity')->distinct()->count('person');
        }
        $duels = $this->between(DB::table('minecraft_duels'), 'played_at', $from, $end);

        return [
            'people' => $actors, 'features' => $features,
            'duels' => (clone $duels)->count(), 'ranked_duels' => (clone $duels)->where('ranked', true)->count(),
            'duel_modes' => $duels->selectRaw('kit, COUNT(*) AS count')->groupBy('kit')->orderByDesc('count')->get(),
        ];
    }

    private function series(CarbonImmutable $start, CarbonImmutable $today, string $interval, ?string $tracking, array $byDay): array
    {
        $buckets = [];
        for ($day = $start; $day->lte($today); $day = $day->addDay()) {
            $date = $day->toDateString();
            $key = match ($interval) {
                'month' => $day->startOfMonth()->toDateString(),
                'week' => $day->startOfWeek()->toDateString(),
                default => $date,
            };
            $buckets[$key] ??= ['from' => $date, 'to' => $date, 'registrations' => 0, 'requests' => 0,
                'completed' => 0, 'tracked_days' => 0, 'active_total' => 0, 'credits' => 0, 'debits' => 0];
            $row = &$buckets[$key];
            $row['to'] = $date;
            foreach (['registrations', 'requests', 'completed'] as $name) {
                $row[$name] += (int) $byDay[$name]->get($date, 0);
            }
            if ($tracking && $date >= $tracking) {
                $row['tracked_days']++;
                $row['active_total'] += (int) $byDay['active']->get($date, 0);
            }
            $coin = $byDay['coins']->get($date);
            $row['credits'] += (int) ($coin->credits ?? 0);
            $row['debits'] += (int) ($coin->debits ?? 0);
            unset($row);
        }

        return array_map(function ($row) {
            $row['active'] = $row['tracked_days'] ? round($row['active_total'] / $row['tracked_days'], 1) : null;
            unset($row['tracked_days'], $row['active_total']);
            return $row;
        }, array_values($buckets));
    }
}
