@php
    $values = array_filter(array_column($series, $metric), fn ($value) => $value !== null);
    $peak = $values === [] ? null : max(1, max($values));
    $n = count($series);
    $labelEvery = max(1, (int) ceil($n / 7));
@endphp
<div class="chart">
    <strong>{{ $title }}</strong>
    @if($peak === null)
        <p class="hint">За этот период журнал посещений ещё не вёлся.</p>
    @else
    <span class="chart-scale"> · шкала до {{ $fmt($peak) }}</span>
    <table class="plot">
        <tr>
            @foreach ($series as $bucket)
                @php($height = $bucket[$metric] > 0 ? max(1, 38 * $bucket[$metric] / $peak) : 0)
                <td>@if($height > 0)<div style="background: {{ $color }}; height: {{ $height }}px"></div>@endif</td>
            @endforeach
        </tr>
    </table>
    <table class="plot-label"><tr>
        @foreach ($series as $bucket)
            <td>@if($loop->index % $labelEvery === 0){{ substr($bucket['from'], 8, 2) }}.{{ substr($bucket['from'], 5, 2) }}@endif</td>
        @endforeach
    </tr></table>
    @endif
</div>
