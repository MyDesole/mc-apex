<!doctype html>
<html lang="ru"><head>
<meta charset="UTF-8">
<title>Отчёт APEX TIERS</title>
<style>
@page { margin: 35pt 39pt 36pt; }
body { margin: 0; font: 9pt 'DejaVu Sans', sans-serif; color: #242335; }
h1 { margin: 0 0 6pt; color: #211431; font-size: 24pt; line-height: 1.15; }
h2 { margin: 19pt 0 7pt; font-size: 15pt; color: #332055; }
h3 { margin: 13pt 0 5pt; font-size: 10pt; color: #332055; }
p { margin: 3pt 0 8pt; line-height: 1.45; }
.meta { color: #605972; }
.intro { border-bottom: 2pt solid #7652ad; padding-bottom: 10pt; }
.kpis { table-layout: fixed; margin: 10pt 0 0; }
.kpis td { padding: 8pt 10pt; background: #f2edf8; border: 2pt solid white; vertical-align: top; }
.kpis b { color: #332055; font-size: 17pt; display: block; }
table { width: 100%; border-collapse: collapse; }
th, td { padding: 4pt 5pt; text-align: left; vertical-align: top; }
thead { display: table-header-group; }
th { color: #3a2a57; background: #f1ebf7; font-weight: bold; }
td { border-bottom: 0.6pt solid #e5dfeb; }
tr { page-break-inside: avoid; }
.num { text-align: right; white-space: nowrap; }
.tight { font-size: 8pt; }
.wrap { overflow-wrap: break-word; word-wrap: break-word; }
.chart { margin: 8pt 0 10pt; page-break-inside: avoid; }
.chart-scale { font-size: 8pt; color: #605972; }
.plot { table-layout: fixed; border-bottom: 0.75pt solid #8d809b; }
.plot td { padding: 0 1px; border: 0; height: 40px; vertical-align: bottom; }
.plot-label { table-layout: fixed; }
.plot-label td { font-size: 7pt; color: #605972; border: 0; padding: 2px 0; white-space: nowrap; }
.page { page-break-before: always; }
.hint { color: #605972; font-size: 8pt; }
</style></head>
<body>
@php
    extract($report, EXTR_SKIP);
    $fmt = fn ($number) => $number === null ? '—' : number_format((float) $number, 0, ',', ' ');
    $date = fn ($day) => \Carbon\CarbonImmutable::parse($day)->format('d.m.Y');
    $modeCounts = $tests['by_tester']->groupBy('mode')->map(fn ($rows) => $rows->sum('count'));
    $methodCounts = $tests['by_tester']->groupBy('method')->map(fn ($rows) => $rows->sum('count'));
@endphp
<div class="intro">
    <h1>Отчёт APEX TIERS</h1>
    <p class="meta">{{ $period['label'] }} · {{ $date($period['from']) }} – {{ $date($period['to']) }} · МСК</p>
    <p class="hint">Сформирован {{ \Carbon\CarbonImmutable::parse($period['generated'])->format('d.m.Y H:i') }}. Последний день показан на момент выгрузки.</p>
</div>
<table class="kpis"><tr>
    <td><b>{{ $fmt($audience['registrations']) }}</b>Регистрации</td>
    <td><b>{{ $fmt($tests['completed']) }}</b>Завершённые тир-тесты</td>
    <td><b>{{ $fmt($activity['people']) }}</b>Аккаунты с действиями</td>
    <td><b>{{ $fmt($economy['net']) }}</b>Изменение кошельков, AC</td>
</tr></table>
<h2>Аудитория</h2>
<table>
    <tbody>
    <tr><td>Всего зарегистрировано на момент отчёта</td><td class="num">{{ $fmt($audience['registered_all']) }}</td></tr>
    <tr><td>Новых аккаунтов с подтверждённой почтой на момент отчёта</td><td class="num">{{ $fmt($audience['email_verified_now']) }}</td></tr>
    <tr><td>Новички, завершившие тир-тест в выбранном периоде</td><td class="num">{{ $fmt($audience['new_players_tested']) }}</td></tr>
    <tr><td>Аккаунты с последней активностью в периоде</td><td class="num">{{ $fmt($audience['accounts_with_last_seen']) }}</td></tr>
    <tr><td>Уникальные авторизованные посетители по журналу посещений</td><td class="num">{{ $fmt($audience['tracked_visitors']) }}</td></tr>
    </tbody>
</table>
<p class="hint">Журнал посещений {{ $audience['tracking_since'] ? 'ведётся с '.$date($audience['tracking_since']) : 'пока пуст' }}. Более ранняя статистика посещений недоступна. Последняя активность отражает только последнее сохранённое время. Гостевые заходы не учитываются.</p>
@include('reports.trend', ['title' => 'Новые регистрации', 'metric' => 'registrations', 'color' => '#7652ad'])
@include('reports.trend', ['title' => 'Завершённые тир-тесты', 'metric' => 'completed', 'color' => '#348876'])
@include('reports.trend', ['title' => 'Активных аккаунтов в день (среднее для недели и месяца)', 'metric' => 'active', 'color' => '#5475a4'])

<h2 class="page">Тир-тесты</h2>
<p>Подано заявок или создано записей {{ $fmt($tests['requested']) }}. Завершено {{ $fmt($tests['completed']) }} тестов у {{ $fmt($tests['players']) }} игроков. Сейчас ожидают {{ $fmt($tests['pending_now']) }}, в работе {{ $fmt($tests['in_progress_now']) }}.</p>
<table>
<tr><th>Режим</th><th class="num">Завершено</th><th>Способ оформления</th><th class="num">Завершено</th></tr>
@foreach (array_keys($methods) as $index => $method)
    @php($mode = array_keys($modes)[$index] ?? null)
    <tr><td>{{ $modes[$mode] ?? '' }}</td><td class="num">{{ $mode ? $fmt($modeCounts->get($mode, 0)) : '' }}</td><td>{{ $methods[$method] }}</td><td class="num">{{ $fmt($methodCounts->get($method, 0)) }}</td></tr>
@endforeach
</table>
<p>Среднее ожидание до взятия заявки у завершённых тестов с отметкой времени: {{ $tests['average_wait_minutes'] === null ? '—' : $fmt($tests['average_wait_minutes']).' мин' }}.</p>
<p class="hint">Учитывается способ оформления в APEX. Записи без отметки в журнале или времени взятия помечаются «Не зафиксировано». В списке результатов серверы указаны по желанию игрока в заявке.</p>
@if(count($tests['requested_by_status']))
    <p>Текущий статус заявок периода @foreach($tests['requested_by_status'] as $status => $count) · {{ $statuses[$status] ?? $status }}: {{ $fmt($count) }} @endforeach</p>
@endif
@if(count($tests['results']))
    <p>Результаты @foreach($tests['results'] as $tier => $count) · {{ $tier }}: {{ $fmt($count) }} @endforeach</p>
@endif
<h3>Кто проводил</h3>
<table>
    <thead><tr><th>Тестер</th><th>Режим</th><th>Оформление</th><th class="num">Тестов</th></tr></thead>
    <tbody>
    @forelse($tests['by_tester'] as $line)
        <tr><td>{{ $line->tester ?? 'Не указан' }}</td><td>{{ $modes[$line->mode] ?? $line->mode }}</td><td>{{ $methods[$line->method] }}</td><td class="num">{{ $fmt($line->count) }}</td></tr>
    @empty
        <tr><td colspan="4">Завершённых тестов за этот период нет.</td></tr>
    @endforelse
    </tbody>
</table>

<h2 class="page">Экономика ApexCoin</h2>
<p>Начислено {{ $fmt($economy['credits']) }}, списано {{ $fmt($economy['debits']) }}. Изменение по журналу {{ $fmt($economy['net']) }} ApexCoin. Операций {{ $fmt($economy['transactions']) }}, кошельков с операциями {{ $fmt($economy['wallets_used']) }}, отправленных подарков {{ $fmt($economy['gifts']) }}.</p>
<p>На текущих балансах {{ $fmt($economy['balance_now']) }} ApexCoin у {{ $fmt($economy['holders_now']) }} аккаунтов с положительным остатком.</p>
<p class="hint">Оборот кошельков включает обе стороны перевода. Категории подарков и клановой казны помогают отличить их от начислений и покупок.</p>
@include('reports.trend', ['title' => 'Начисления ApexCoin', 'metric' => 'credits', 'color' => '#348876'])
@include('reports.trend', ['title' => 'Списания ApexCoin', 'metric' => 'debits', 'color' => '#7652ad'])
<table class="tight">
    <thead><tr><th>Источник</th><th class="num">Операций</th><th class="num">Начислено</th><th class="num">Списано</th></tr></thead>
    <tbody>
    @forelse($economy['sources'] as $line)
        <tr><td>{{ $line['label'] }}</td><td class="num">{{ $fmt($line['count']) }}</td><td class="num">{{ $fmt($line['credits']) }}</td><td class="num">{{ $fmt($line['debits']) }}</td></tr>
    @empty
        <tr><td colspan="4">Операций за этот период нет.</td></tr>
    @endforelse
    </tbody>
</table>
<h3>Выплаты тестерам</h3>
<table>
<thead><tr><th>Операция</th><th class="num">Рубли</th><th class="num">ApexCoin</th></tr></thead>
<tbody>
@foreach (['tester_earned' => 'Начислено за период', 'tester_paid' => 'Выплачено за период', 'tester_pending_now' => 'Ожидает выплаты сейчас'] as $key => $label)
    <tr><td>{{ $label }}</td><td class="num">{{ $fmt($economy[$key]['rub']) }}</td><td class="num">{{ $fmt($economy[$key]['coins']) }}</td></tr>
@endforeach
</tbody>
</table>

<h2 class="page">Чем занимались игроки</h2>
<p>{{ $fmt($activity['people']) }} уникальных аккаунтов с действиями из таблицы. В нескольких строках может учитываться один и тот же аккаунт.</p>
<table class="tight">
    <thead><tr><th>Раздел</th><th>Действие</th><th class="num">Событий</th><th class="num">Аккаунтов</th></tr></thead>
    <tbody>
    @foreach($activity['features'] as $line)
        <tr><td>{{ $line['group'] }}</td><td>{{ $line['label'] }}</td><td class="num">{{ $fmt($line['events']) }}</td><td class="num">{{ $fmt($line['people']) }}</td></tr>
    @endforeach
    </tbody>
</table>
<h3>Игровой сервер</h3>
<p>Дуэлей, переданных сервером на сайт: {{ $fmt($activity['duels']) }}, из них рейтинговых {{ $fmt($activity['ranked_duels']) }}.</p>
@if(count($activity['duel_modes']))
<table class="tight">
    <thead><tr><th>Режим дуэли</th><th class="num">Дуэлей</th></tr></thead>
    <tbody>@foreach($activity['duel_modes'] as $line)<tr><td>{{ $line->kit }}</td><td class="num">{{ $fmt($line->count) }}</td></tr>@endforeach</tbody>
</table>
@endif
<p class="hint">История построена по записям, сохранившимся в проекте. По бриджу учитываются текущие подтверждённые записи; повторная проверка может заменить предыдущую. Данные о дуэлях появляются с момента подключения записи результатов сервера.</p>

@if(count($tests['register']))
<h2 class="page">Журнал завершённых тир-тестов</h2>
<table class="tight" style="table-layout: fixed">
    <thead><tr><th style="width: 21%">Дата, МСК</th><th style="width: 28%">Игрок и тестер</th><th style="width: 23%">Режим и оформление</th><th style="width: 28%">Результат и серверы из заявки</th></tr></thead>
    <tbody>
    @foreach($tests['register'] as $test)
        <tr>
            <td>{{ $test->completed_at }}<br><span class="hint">#{{ $test->id }}</span></td>
            <td class="wrap"><b>{{ $test->player ?? '—' }}</b><br>{{ $test->tester ?? 'Тестер не указан' }}</td>
            <td>{{ $modes[$test->mode] ?? $test->mode }}<br>{{ $methods[$test->method] }}</td>
            <td class="wrap"><b>{{ $test->result_tier ?? '—' }}@if($test->score !== null) · {{ $test->score }}%@endif</b>
                @if($test->servers)<br><span class="hint">{{ implode(', ', $test->servers) }}</span>@endif
            </td>
        </tr>
    @endforeach
    </tbody>
</table>
@endif
</body></html>
