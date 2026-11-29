<?php

namespace App\Domains\Players\Services;

use App\Domains\Players\Support\EchoSeason;
use App\Domains\Players\Support\EchoStory;
use App\Domains\Shop\Models\ShopItem;
use App\Domains\Shop\Models\UserInventory;
use App\Domains\Users\Models\User;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\ValidationException;

final class EchoAdventureService
{
    private function row(User $user, bool $lock = false): ?object
    {
        $q = DB::table('echo_adventures')->where('user_id', $user->id);

        return ($lock ? $q->lockForUpdate() : $q)->first();
    }

    private function json(?object $row, string $key): array
    {
        return json_decode($row?->$key ?? '[]', true);
    }

    private function deny(string $message): never
    {
        throw ValidationException::withMessages(['campaign' => $message]);
    }

    private function update(User $user, array $values): void
    {
        foreach ($values as $key => $value) {
            if (is_array($value)) {
                $values[$key] = json_encode($value, JSON_UNESCAPED_UNICODE);
            }
        }
        DB::table('echo_adventures')->where('user_id', $user->id)->update($values + ['updated_at' => now()]);
    }

    private function proof(User $user): array
    {
        $trips = DB::table('pet_expeditions')->where('user_id', $user->id)->whereNotNull('claimed_at')->whereNull('recalled_at')->count();

        return [
            'expedition' => $trips > 0, 'expeditions' => $trips,
            'dungeons' => DB::table('dungeon_runs')->where('user_id', $user->id)->where('status', 'cleared')->distinct()->pluck('dungeon')->all(),
            'miner' => DB::table('miner_runs')->where('user_id', $user->id)->where('status', 'finished')->where('coins', '>', 0)->exists(),
            'arena' => DB::table('pet_battles')->where('user_id', $user->id)->whereIn('status', ['won', 'lost'])->exists(),
        ];
    }

    private function satisfied(string|array $condition, array $proof, array $visits, int $chapter): bool
    {
        if (is_array($condition)) {
            return collect($condition)->every(fn ($c) => $this->satisfied($c, $proof, $visits, $chapter));
        }
        if (str_starts_with($condition, 'visit:')) {
            return in_array(substr($condition, 6), $visits, true);
        }
        if (str_starts_with($condition, 'dungeon:')) {
            return in_array(substr($condition, 8), $proof['dungeons'], true);
        }
        if (str_starts_with($condition, 'expeditions:')) {
            return $proof['expeditions'] >= (int) substr($condition, 12);
        }
        if (str_starts_with($condition, 'chapter:')) {
            return $chapter >= (int) substr($condition, 8);
        }

        return (bool) ($proof[$condition] ?? false);
    }

    private function trust(?object $row): int
    {
        $decisions = $this->json($row, 'decisions');
        $value = 0;
        foreach ([2, 7] as $chapter) {
            foreach (EchoSeason::chapters()[$chapter]['decision']['options'] as $option) {
                if (($decisions[$chapter] ?? null) === $option['key']) {
                    $value += $option['trust'];
                }
            }
        }
        $quests = $this->json($row, 'quests');
        foreach (['mill', 'sava'] as $key) {
            if (($quests[$key] ?? 0) >= count(EchoSeason::quests()[$key]['steps'])) {
                $value++;
            }
        }

        return $value;
    }

    private function preparation(?object $row): array
    {
        $quests = $this->json($row, 'quests');
        $evidence = $this->json($row, 'evidence');
        $stations = [
            ['name' => 'Основной контур', 'ready' => in_array('ground', $evidence, true), 'quest' => null],
            ['name' => 'Первичный резерв', 'ready' => in_array('reserve', $evidence, true), 'quest' => null],
        ];
        foreach (['bran' => 'Независимый затвор', 'sava' => 'Безопасный перенос', 'vel' => 'Проверенный маршрут'] as $key => $name) {
            $stations[] = ['name' => $name, 'ready' => ($quests[$key] ?? 0) >= count(EchoSeason::quests()[$key]['steps']), 'quest' => $key];
        }

        return ['stations' => $stations, 'ready' => collect($stations)->every('ready'), 'count' => collect($stations)->where('ready', true)->count()];
    }

    private function endingOptions(object $row): array
    {
        $prepared = $this->preparation($row)['ready'];
        $quests = $this->json($row, 'quests');
        $all = collect(EchoSeason::quests())->every(fn ($q, $key) => ($quests[$key] ?? 0) >= count($q['steps']));
        $trust = $this->trust($row);
        $conditions = [
            'morning' => [$prepared, 'Завершите истории Брана, Савы и Вель и проверьте основные станции.'],
            'keeper' => [! $prepared, 'Этот путь нужен, только пока независимый резерв не готов.'],
            'departure' => [$prepared && $trust >= 2, 'Нужны полный резерв и доверие Эхо. Его укрепляют разговоры в главах 2 и 7, помощь Саве и восстановление мельницы.'],
            'silence' => [true, 'Возвращённая память исчезнет. Эхо останется жив, но перестанет говорить и узнавать вас.'],
            'witnesses' => [$prepared && $all && $trust >= 2, 'Помогите всем восьми героям, подготовьте резерв и заслужите доверие Эхо.'],
        ];
        $result = [];
        foreach (EchoSeason::endings() as $key => $ending) {
            $secret = $key === 'witnesses' && ! $conditions[$key][0];
            $result[] = ['key' => $key, 'title' => $secret ? 'Нераскрытый путь' : $ending['title'],
                'summary' => $secret ? 'У жителей ещё есть незаконченные истории.' : $ending['summary'],
                'available' => $conditions[$key][0], 'requirement' => $conditions[$key][1], 'dangerous' => $key === 'silence'];
        }

        return $result;
    }

    public function state(User $user): array
    {
        $row = $this->row($user);
        $proof = $this->proof($user);
        $chapter = (int) ($row?->chapter ?? 1);
        $shown = min($chapter, EchoSeason::TOTAL);
        $data = EchoSeason::chapters()[$shown];
        $evidence = $this->json($row, 'evidence');
        $visits = $this->json($row, 'visits');
        $progress = $this->json($row, 'quests');
        $decisions = $this->json($row, 'decisions');
        $objectives = [];
        $prior = true;
        if ($row && ! $row->completed_at) {
            foreach ($data['evidence'] as $item) {
                $collected = in_array($item['key'], $evidence, true);
                $objectives[] = ['key' => $item['key'], 'title' => $item['title'], 'hint' => $item['hint'], 'place' => $item['place'],
                    'collected' => $collected, 'ready' => $prior && $this->satisfied($item['requires'], $proof, $visits, $chapter), 'text' => $collected ? $item['text'] : null, 'activity' => $this->publicActivity($row, $item['activity'] ?? null, 'main:'.$item['key']), 'npc' => $item['npc'], 'portrait' => $item['portrait']];
                $prior = $prior && $collected;
            }
        }
        $journal = [];
        foreach (EchoSeason::chapters() as $number => $c) {
            foreach ($c['evidence'] as $item) {
                if (in_array($item['key'], $evidence, true)) {
                    $journal[] = ['chapter' => (int) $number, 'title' => $item['title'], 'text' => $item['text']];
                }
            }
        }
        $quests = [];
        foreach (EchoSeason::quests() as $key => $quest) {
            $unlocked = $row && $chapter >= $quest['unlock'];
            $step = (int) ($progress[$key] ?? 0);
            $done = $step >= count($quest['steps']);
            $current = $quest['steps'][min($step, count($quest['steps']) - 1)];
            $quests[] = ['key' => $key, 'title' => $quest['title'], 'npc' => $quest['npc'], 'portrait' => $quest['portrait'], 'unlock' => $quest['unlock'],
                'summary' => $quest['summary'], 'unlocked' => (bool) $unlocked, 'step' => $step, 'total' => count($quest['steps']), 'done' => $done,
                'ready' => $unlocked && ! $done && (! $row->completed_at || $row->ending === 'keeper') && $this->satisfied($current['requires'], $proof, $visits, $chapter),
                'current' => $unlocked && ! $done ? ['title' => $current['title'], 'hint' => $current['hint'], 'place' => $current['place'], 'activity' => $this->publicActivity($row, $current['activity'] ?? null, 'side:'.$key.':'.$step)] : null,
                'world' => $done ? $quest['world'] : null,
                'memories' => $unlocked ? array_map(fn ($s, $index) => ['step' => $index, 'title' => $s['title']], array_slice($quest['steps'], 0, $step), array_keys(array_slice($quest['steps'], 0, $step))) : []];
        }
        $ending = $row?->ending ? EchoSeason::endings()[$row->ending] : null;
        $post = DB::table('echo_expeditions')->where('user_id', $user->id)->where('mission', 'guardian_post')->whereNotNull('completed_at')->value('state');
        $postOutcome = $post ? (json_decode($post, true)['guardian']['outcome'] ?? null) : null;
        $postRecord = $postOutcome ? ['title' => 'Смотритель последней смены', 'outcome' => $postOutcome, 'text' => $postOutcome === 'restored' ? 'Служебная память поста восстановлена. Смотритель снова считает вышедших, не вычёркивая ожидающих. Исходный приказ сохранён в общей описи.' : 'Боевой контур поста отключён. Машина больше не удерживает людей из-за неполной ведомости. Журнал скопирован; повреждённая служебная память отмечена отдельно.'] : null;

        return ['edition' => 'season', 'campaign_title' => EchoSeason::data()['title'], 'total' => EchoSeason::TOTAL,
            'started' => (bool) $row, 'available' => true, 'chapter' => $shown, 'completed' => (bool) $row?->completed_at,
            'intro_seen' => (bool) $row?->intro_seen_at, 'title' => $data['title'], 'subtitle' => $data['subtitle'], 'art' => $data['art'],
            'seals' => $row?->completed_at ? ($row->ending === 'keeper' ? 1 : 0) : $data['seals'],
            'ready' => (bool) $row?->intro_seen_at && count($objectives) > 0 && collect($objectives)->every('collected'),
            'choice' => $decisions[$shown] ?? null, 'decision' => $row && ! $row->completed_at ? $data['decision'] : null,
            'post_record' => $postRecord,
            'secret_location' => app(EchoQuarterService::class)->discovery($row),
            'village' => app(EchoVillageState::class)->build($quests, $row?->ending, DB::table('echo_expeditions')->where('user_id', $user->id)->where('mission', 'duo_lantern')->whereNotNull('completed_at')->exists(), $postOutcome),
            'objectives' => $objectives, 'journal' => $journal, 'side_quests' => $quests,
            'chronicle' => app(EchoChronicleService::class)->state($user, $row),
            'chapters' => collect(EchoSeason::chapters())->map(fn ($c, $n) => ['id' => (int) $n, 'title' => $row && $n <= $chapter ? $c['title'] : "Глава {$n}", 'unlocked' => (bool) $row && $n <= $chapter, 'completed' => $n < $chapter])->values()->all(),
            'preparation' => $this->preparation($row), 'trust' => $this->trust($row),
            'endings' => $row && $chapter >= 9 && ! $row->completed_at ? $this->endingOptions($row) : [],
            'ending' => $ending ? ['key' => $row->ending, 'title' => $ending['title'], 'world' => $ending['world'], 'memento' => $ending['memento']] : null,
            'ending_history' => $this->json($row, 'ending_history'),
            'can_release' => $row?->ending === 'keeper' && $this->preparation($row)['ready'],
            'reward' => $row?->completed_at ? ['title' => 'Свидетель', 'badge' => 'След Эхо'] : null,
            'legacy_available' => DB::table('echo_campaigns')->where('user_id', $user->id)->exists(),
        ];
    }

    public function start(User $user): array
    {
        DB::table('echo_adventures')->insertOrIgnore(['user_id' => $user->id, 'chapter' => 1, 'evidence' => '[]', 'visits' => '[]', 'quests' => '[]', 'activities' => '[]', 'decisions' => '[]', 'ending_history' => '[]', 'created_at' => now(), 'updated_at' => now()]);

        return $this->state($user);
    }

    public function visit(User $user, string $place): array
    {
        if (! in_array($place, EchoSeason::PLACES, true)) {
            $this->deny('Здесь нет сюжетной встречи.');
        }
        if (in_array($place, EchoStory::CITADEL, true) && ! $user->citadel_unlocked_at) {
            $this->deny('Сначала откройте Врата Цитадели.');
        }
        DB::transaction(function () use ($user, $place) {
            $row = $this->row($user, true);
            if (! $row || (! $row->intro_seen_at && ! $row->completed_at)) {
                return;
            }
            $visits = $this->json($row, 'visits');
            $visits[] = $place;
            $this->update($user, ['visits' => array_values(array_unique($visits))]);
        }, 3);

        return $this->state($user);
    }

    private function decision(object $row, int $chapter, ?string $choice): array
    {
        $decisions = $this->json($row, 'decisions');
        $config = EchoSeason::chapters()[$chapter]['decision'];
        if ($config) {
            if (! in_array($choice, array_column($config['options'], 'key'), true)) {
                $this->deny('Выберите ответ перед продолжением сцены.');
            }
            $decisions[$chapter] = $choice;
        }

        return $decisions;
    }

    private function assertEnding(object $row, ?string $ending): void
    {
        $option = collect($this->endingOptions($row))->firstWhere('key', $ending);
        if (! $option || ! $option['available']) {
            $this->deny($option['requirement'] ?? 'Выберите доступный исход истории.');
        }
    }

    public function act(User $user, array $input): array
    {
        DB::transaction(function () use ($user, $input) {
            $row = $this->row($user, true);
            if (! $row) {
                $this->deny('Сначала начните историю.');
            }
            $chapter = (int) $input['chapter'];
            if ($chapter < (int) $row->chapter) {
                return;
            }
            if ($chapter !== (int) $row->chapter || $row->completed_at) {
                $this->deny('Эта глава ещё не открыта.');
            }
            if ($input['action'] === 'intro') {
                if (! $row->intro_seen_at) {
                    $this->update($user, ['intro_seen_at' => now()]);
                }

                return;
            }
            if (! $row->intro_seen_at) {
                $this->deny('Сначала откройте вступление главы.');
            }
            $evidence = $this->json($row, 'evidence');
            $config = EchoSeason::chapters()[$chapter];
            if ($input['action'] === 'collect') {
                $item = collect($config['evidence'])->firstWhere('key', $input['key'] ?? '');
                if (! $item || ! $this->satisfied($item['requires'], $this->proof($user), $this->json($row, 'visits'), $chapter)) {
                    $this->deny('Для этой находки ещё не выполнено условие.');
                }
                foreach ($config['evidence'] as $previous) {
                    if ($previous['key'] === $item['key']) {
                        break;
                    }
                    if (! in_array($previous['key'], $evidence, true)) {
                        $this->deny('Сначала исследуйте предыдущие находки главы.');
                    }
                }
                if (isset($item['activity']) && ! isset($this->json($row, 'activities')['main:'.$item['key']])) {
                    $this->deny('Сначала завершите исследование этой находки.');
                }
                $evidence[] = $item['key'];
                $this->update($user, ['evidence' => array_values(array_unique($evidence))]);

                return;
            }
            foreach ($config['evidence'] as $item) {
                if (! in_array($item['key'], $evidence, true)) {
                    $this->deny('Сначала соберите все находки главы.');
                }
            }
            $decisions = $this->decision($row, $chapter, $input['choice'] ?? null);
            $ending = null;
            if ($chapter === EchoSeason::TOTAL) {
                $ending = $input['ending'] ?? null;
                $this->assertEnding($row, $ending);
                if ($ending === 'silence' && ($input['confirmation'] ?? '') !== 'Я выбираю Час тишины') {
                    $this->deny('Час тишины требует отдельного подтверждения потери памяти.');
                }
                $this->reward($user);
            }
            $this->update($user, ['chapter' => $chapter + 1, 'intro_seen_at' => null, 'visits' => [], 'decisions' => $decisions, 'ending' => $ending,
                'completed_at' => $ending ? now() : null, 'ending_history' => $ending ? [$ending] : []]);
        }, 3);

        return $this->state($user);
    }

    public function side(User $user, string $key, int $step): array
    {
        DB::transaction(function () use ($user, $key, $step) {
            $row = $this->row($user, true);
            $quest = EchoSeason::quests()[$key] ?? null;
            if (! $row || ! $quest || (int) $row->chapter < $quest['unlock']) {
                $this->deny('Эта история ещё не открыта.');
            }
            $progress = $this->json($row, 'quests');
            $current = (int) ($progress[$key] ?? 0);
            if ($step < $current) {
                return;
            }
            if ($row->completed_at && $row->ending !== 'keeper') {
                $this->deny('Эта история осталась незавершённой в выбранном финале. Записанные встречи можно пересматривать.');
            }
            if ($step !== $current || ! isset($quest['steps'][$step])) {
                $this->deny('Продолжайте историю по порядку.');
            }
            if (! $this->satisfied($quest['steps'][$step]['requires'], $this->proof($user), $this->json($row, 'visits'), $row->chapter)) {
                $this->deny('Сначала выполните условие этой встречи.');
            }
            if (isset($quest['steps'][$step]['activity']) && ! isset($this->json($row, 'activities')['side:'.$key.':'.$step])) {
                $this->deny('Сначала завершите действие этой встречи.');
            }
            $progress[$key] = $step + 1;
            $this->update($user, ['quests' => $progress]);
        }, 3);

        return $this->state($user);
    }

    public function scene(User $user, array $input): array
    {
        $row = $this->row($user);
        if (! $row) {
            $this->deny('Сначала начните историю.');
        }
        $part = $input['part'];
        $chapter = (int) $input['chapter'];
        $state = $this->state($user);
        if ($part === 'encounter') {
            if ($row->completed_at || $chapter !== (int) $row->chapter || ! $row->intro_seen_at) {
                $this->deny('Эта встреча сейчас недоступна.');
            }
            $item = collect(EchoSeason::chapters()[$chapter]['evidence'])->firstWhere('key', $input['key'] ?? '');
            $objective = collect($state['objectives'])->firstWhere('key', $input['key'] ?? '');
            if (! $item || ! $objective) {
                $this->deny('Встреча не найдена.');
            }
            $blocked = ! $objective['ready'];
            $lines = $blocked ? [['speaker' => $item['npc'], 'text' => $item['hint']]] : $item['encounter'];

            return ['chapter' => $chapter, 'part' => 'encounter', 'key' => $item['key'], 'title' => $item['title'], 'art' => EchoSeason::chapters()[$chapter]['art'], 'seals' => $state['seals'], 'lines' => $lines, 'replay' => $blocked || $objective['collected'], 'activity' => $objective['activity']];
        }
        if ($part === 'side') {
            $key = $input['quest'] ?? '';
            $quest = EchoSeason::quests()[$key] ?? null;
            $step = (int) ($input['step'] ?? -1);
            $progress = $this->json($row, 'quests');
            $current = (int) ($progress[$key] ?? 0);
            if (! $quest || $row->chapter < $quest['unlock'] || ! isset($quest['steps'][$step]) || $step > $current) {
                $this->deny('Эта встреча ещё не открыта.');
            }
            if ($step === $current && $row->completed_at && $row->ending !== 'keeper') {
                $this->deny('После этого финала доступны только уже записанные встречи.');
            }
            if ($step === $current && ! $this->satisfied($quest['steps'][$step]['requires'], $this->proof($user), $this->json($row, 'visits'), $row->chapter)) {
                $this->deny('Сначала выполните условие встречи.');
            }

            return ['chapter' => $state['chapter'], 'part' => 'side', 'quest' => $key, 'step' => $step, 'replay' => $step < $current, 'title' => $quest['title'].' · '.$quest['steps'][$step]['title'], 'art' => $quest['art'], 'lines' => $quest['steps'][$step]['lines'], 'activity' => $this->publicActivity($row, $quest['steps'][$step]['activity'] ?? null, 'side:'.$key.':'.$step), 'seals' => $state['seals']];
        }
        if ($part === 'release') {
            if (! $state['can_release']) {
                $this->deny('Завершите подготовку независимого резерва.');
            }

            return ['chapter' => 10, 'part' => 'release', 'title' => 'Наконец-то домой', 'art' => 'village', 'seals' => 0, 'lines' => [
                ['speaker' => 'Бран', 'text' => 'Я отключил старую линию при Саве, Вель проверила обратный ход. Механизм продолжает работать сам; осталось только спросить того, кого мы пришли забирать.'],
                ['speaker' => 'Вы', 'text' => 'Все соединения проверены. Если ты готов, я расстегну последнюю застёжку и подожду рядом, пока резерв примет нагрузку.'], ['speaker' => 'Эхо', 'text' => 'Расстёгивай, только ягоду со стола захвати, я её на потом откладывал. Если опять оставлю здесь, Ивар решит, что мне ещё нужно принести еду.'],
                ['speaker' => 'Рассказчик', 'text' => 'Независимые станции принимают нагрузку. Эхо подходит к выходу, несколько раз оглядывается на оставшийся стол и наконец идёт дальше, не дожидаясь, пока ему дадут новое поручение.']]];
        }
        if ($part === 'epilogue') {
            if (! $row->completed_at || $chapter !== 10) {
                $this->deny('Сначала завершите историю.');
            }
            $ending = EchoSeason::endings()[$row->ending];

            return ['chapter' => 10, 'part' => $part, 'title' => $ending['title'], 'art' => EchoSeason::data()['epilogues'][$row->ending]['art'], 'seals' => $state['seals'], 'lines' => array_merge(EchoSeason::data()['epilogues'][$row->ending]['lines'], app(EchoChronicleService::class)->echoes($row, 10, 'epilogue', $row->ending))];
        }
        if ($chapter > (int) $row->chapter) {
            $this->deny('Эта глава ещё не открыта.');
        }
        if ($part === 'outro' && $chapter === (int) $row->chapter && ! $state['ready']) {
            $this->deny('Сначала исследуйте находки главы.');
        }
        if ($chapter === 10 && $part === 'outro') {
            $ending = $row->completed_at ? ($input['ending'] ?? $row->ending) : ($input['ending'] ?? null);
            $this->assertEndingForReplay($row, $ending);
            $data = EchoSeason::endings()[$ending];

            return ['chapter' => 10, 'part' => 'outro', 'ending' => $ending, 'title' => $data['title'], 'art' => $data['art'] ?? ($ending === 'silence' ? 'prison' : 'village'), 'seals' => $ending === 'keeper' ? 1 : 0, 'lines' => array_merge($data['lines'], app(EchoChronicleService::class)->echoes($row, 10, 'outro', $ending)), 'free_at' => $data['free_at']];
        }
        $decisions = $this->json($row, 'decisions');
        if ($part === 'outro' && $chapter === (int) $row->chapter) {
            $decisions = $this->decision($row, $chapter, $input['choice'] ?? null);
        }

        $scene = EchoSeason::dialogue($chapter, $part, $decisions);
        $scene['lines'] = array_merge($scene['lines'], app(EchoChronicleService::class)->echoes($row, $chapter, $part));

        return $scene;
    }

    private function assertEndingForReplay(object $row, ?string $ending): void
    {
        if ($row->completed_at) {
            if (! $ending || ! in_array($ending, $this->json($row, 'ending_history'), true)) {
                $this->deny('Можно пересмотреть только выбранный финал.');
            }

            return;
        }
        $this->assertEnding($row, $ending);
    }

    public function release(User $user): array
    {
        DB::transaction(function () use ($user) {
            $row = $this->row($user, true);
            if (! $row) {
                $this->deny('История не найдена.');
            }
            $history = $this->json($row, 'ending_history');
            if ($row->ending === 'morning' && in_array('keeper', $history, true)) {
                return;
            }
            if ($row->ending !== 'keeper' || ! $this->preparation($row)['ready']) {
                $this->deny('Завершите подготовку независимого резерва.');
            }
            $history[] = 'morning';
            $this->update($user, ['ending' => 'morning', 'ending_history' => $history]);
        }, 3);

        return $this->state($user);
    }

    private function publicActivity(?object $row, ?array $config, string $id): ?array
    {
        if (! $config) {
            return null;
        }
        unset($config['answer']);
        $config['solved'] = isset($this->json($row, 'activities')[$id]);
        if (! $config['solved']) {
            unset($config['explanation']);
        }

        return $config;
    }

    public function activity(User $user, array $input): array
    {
        DB::transaction(function () use ($user, $input) {
            $row = $this->row($user, true);
            if (! $row) {
                $this->deny('Сначала начните историю.');
            }
            $key = $input['key'];
            $kind = $input['kind'];
            $step = (int) ($input['step'] ?? -1);
            $savedId = $kind === 'main' ? 'main:'.$key : 'side:'.$key.':'.$step;
            if (isset($this->json($row, 'activities')[$savedId])) {
                return;
            }
            if ($kind === 'main') {
                if ($row->completed_at || (int) $row->chapter !== (int) $input['chapter'] || ! $row->intro_seen_at) {
                    $this->deny('Это исследование сейчас недоступно.');
                }
                $items = EchoSeason::chapters()[$row->chapter]['evidence'];
                $item = collect($items)->firstWhere('key', $key);
                if (! $item) {
                    $this->deny('Находка не найдена.');
                }
                foreach ($items as $previous) {
                    if ($previous['key'] === $key) {
                        break;
                    }
                    if (! in_array($previous['key'], $this->json($row, 'evidence'), true)) {
                        $this->deny('Исследуйте предыдущие находки главы.');
                    }
                }
                $id = 'main:'.$key;
            } else {
                $quest = EchoSeason::quests()[$key] ?? null;
                $progress = $this->json($row, 'quests');
                if (! $quest || $row->chapter < $quest['unlock'] || (int) ($progress[$key] ?? 0) !== $step || ! isset($quest['steps'][$step])) {
                    $this->deny('Эта встреча сейчас недоступна.');
                }
                if ($row->completed_at && $row->ending !== 'keeper') {
                    $this->deny('Это прохождение уже завершено.');
                }
                $item = $quest['steps'][$step];
                $id = 'side:'.$key.':'.$step;
            }
            $config = $item['activity'] ?? null;
            if (! $config || ! $this->satisfied($item['requires'], $this->proof($user), $this->json($row, 'visits'), $row->chapter)) {
                $this->deny('Сначала выполните условие исследования.');
            }
            $activities = $this->json($row, 'activities');
            if (isset($activities[$id])) {
                return;
            }
            $answer = $input['answers'];
            $expected = $config['answer'];
            if (in_array($config['type'], ['select', 'inspect'], true)) {
                sort($answer);
                sort($expected);
            }
            if ($answer !== $expected) {
                $this->deny(match ($config['type']) {
                    'inspect' => 'Осмотрите все указанные предметы, прежде чем записывать выводы.', 'select' => 'Не все выводы подтверждаются найденными данными. Сверьтесь с подсказкой и попробуйте снова.', default => 'Порядок пока не сходится. Сверьтесь с отметками и попробуйте снова — предметы и прогресс не потеряны.'
                });
            }
            $activities[$id] = ['answers' => $input['answers'], 'at' => now()->toIso8601String()];
            $this->update($user, ['activities' => $activities]);
        }, 3);

        return $this->state($user);
    }

    private function reward(User $user): void
    {
        User::whereKey($user->id)->lockForUpdate()->firstOrFail(['id']);
        foreach ([['echo-witness-title', 'Титул «Свидетель»', 'profile_title', 'echo_witness', ['text' => 'Свидетель']], ['echo-footprint-badge', 'Значок «След Эхо»', 'badge', 'echo_footprint', ['icon' => 'footprints', 'color' => '#b6c8ed']]] as [$slug,$name,$type,$effect,$metadata]) {
            $item = ShopItem::firstOrCreate(['slug' => $slug], ['name' => $name, 'description' => 'За завершение истории Эхо.', 'type' => $type, 'effect_value' => $effect, 'rarity' => 'legendary', 'price' => 0, 'is_active' => false, 'is_consumable' => false, 'is_repeatable' => false, 'metadata' => $metadata + ['story_only' => true, 'non_transferable' => true]]);
            UserInventory::firstOrCreate(['user_id' => $user->id, 'shop_item_id' => $item->id], ['quantity' => 1, 'acquired_at' => now(), 'paid_price' => 0]);
        }
    }
}
