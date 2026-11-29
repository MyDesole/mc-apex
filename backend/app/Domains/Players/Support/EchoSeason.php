<?php

namespace App\Domains\Players\Support;

final class EchoSeason
{
    public const TOTAL = 10;

    public const PLACES = ['museum', 'pets', 'farm', 'miner', 'expeditions', 'arena', 'academy', 'gear', 'dungeon', 'lavka'];

    public static function data(): array
    {
        static $data;

        return $data ??= json_decode(file_get_contents(resource_path('story/echo-season.json')), true, 512, JSON_THROW_ON_ERROR);
    }

    public static function chapters(): array
    {
        return self::data()['chapters'];
    }

    public static function quests(): array
    {
        return self::data()['quests'];
    }

    public static function endings(): array
    {
        return self::data()['endings'];
    }

    public static function dialogue(int $chapter, string $part, array $decisions): array
    {
        $data = self::chapters()[$chapter];
        $lines = $data[$part];
        if ($part === 'outro' && $chapter === 9) {
            $lines[] = ($decisions[9] ?? null) === 'renar'
                ? ['speaker' => 'Ренар', 'text' => 'Я сам вынесу обе книги. Если начну объяснять, что дед не мог поступить иначе, попроси меня сперва дочитать ту страницу, которую мы нашли последней.']
                : ['speaker' => 'Лика', 'text' => 'Я открою архив утром, когда вернётся Ная. Копии уже вне Цитадели, так что запереть мою дверь будет недостаточно, если кому-нибудь снова захочется убрать документы.'];
        }
        if ($part === 'outro' && $chapter === 7) {
            $lines[] = ['speaker' => 'Эхо', 'text' => ($decisions[7] ?? null) === 'direct'
                ? 'Иди за записью, я буду здесь. Если слишком долго не вернёшься, выйду тебе навстречу, только не надо потом говорить, что велел мне ждать.'
                : 'Я, наверное, ещё немного помолчу, но ты можешь пока не уходить. Вдвоём отсюда слышно меньше того, что мне чудится за стеной.'];
        }

        return ['chapter' => $chapter, 'part' => $part, 'title' => $data['title'], 'art' => $data['art'], 'seals' => $data['seals'], 'lines' => $lines];
    }
}
