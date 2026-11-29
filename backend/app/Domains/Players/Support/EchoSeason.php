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
                ? ['speaker' => 'Ренар', 'text' => 'Я сам опубликую приказы деда. Защищать жителей — не значит охранять семейную ложь.']
                : ['speaker' => 'Лика', 'text' => 'Архив откроется без разрешения коменданта. Люди смогут прочитать оригиналы и сделать собственные выводы.'];
        }
        if ($part === 'outro' && $chapter === 7) {
            $lines[] = ['speaker' => 'Эхо', 'text' => ($decisions[7] ?? null) === 'direct'
                ? 'Да. Только не превращай меня в следующую загадку. Я и сам хочу знать ответ.'
                : 'Спасибо, что не ушёл. Если я замолчу — это не значит, что хочу остаться один.'];
        }

        return ['chapter' => $chapter, 'part' => $part, 'title' => $data['title'], 'art' => $data['art'], 'seals' => $data['seals'], 'lines' => $lines];
    }
}
