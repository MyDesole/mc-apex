<?php

namespace App\Console\Commands;

use App\Domains\Clan\Models\Clan;
use App\Domains\News\Models\News;
use App\Domains\Project\Models\ChangelogEntry;
use DateTimeInterface;
use Illuminate\Console\Command;
use Illuminate\Support\Facades\File;
use Illuminate\Support\Str;
use RuntimeException;

class SitemapCommand extends Command
{
    protected $signature = 'sitemap:generate {--path= : Куда записать (по умолчанию frontend/dist/sitemap.xml)}';

    protected $description = 'Собрать sitemap.xml и HTML открытых страниц для поисковиков';

    private const PAGES = [
        '/' => ['Рейтинг Minecraft PvP, тир-тесты и кланы', 'APEX TIERS — рейтинг игроков Minecraft PvP и бриджа. Пройди тир-тест, найди клан и участвуй в турнирах.'],
        '/players' => ['Рейтинг игроков Minecraft PvP', 'Рейтинг игроков APEX по тирам от S до E. Смотри места игроков, рейтинговые очки и результаты тир-тестов.'],
        '/duels' => ['Дуэли, BedWars и FastBridge', 'Игровые режимы сервера ApexPvP: дуэли Minecraft, BedWars и FastBridge. Здесь собраны результаты матчей и статистика игроков.'],
        '/guides' => ['Гайды по APEX TIERS', 'Как начать играть на ApexPvP, привязать Minecraft-ник, пройти тир-тест и вступить в клан.'],
        '/rules' => ['Правила тир-тестов Minecraft PvP', 'Правила прохождения тир-тестов на APEX TIERS и требования к участникам.'],
        '/about' => ['О проекте APEX TIERS', 'Как устроены тиры и рейтинг Minecraft PvP на APEX, кто проводит проверки и как попасть в рейтинг.'],
        '/forum' => ['Форум Minecraft на APEX', 'Форум сообщества ApexPvP: обсуждение PvP, игровых режимов и событий сервера.'],
        '/feed' => ['Лента игроков и кланов APEX', 'Публичные публикации игроков и кланов APEX TIERS.'],
        '/news' => ['Новости Minecraft-сервера ApexPvP', 'Новости APEX TIERS и ApexPvP: события сообщества, изменения режимов, сезоны и турниры.'],
        '/clans' => ['Рейтинг кланов Minecraft PvP', 'Кланы игроков APEX TIERS: составы, места в рейтинге, мощность и результаты клановых войн.'],
        '/tournaments' => ['Турниры по Minecraft PvP и бриджу', 'Турниры APEX TIERS: расписание, форматы, регистрация и призовые фонды.'],
        '/respects' => ['Рейтинг респектов APEX TIERS', 'Таблица игроков с наибольшим числом респектов за неделю.'],
        '/shop' => ['Магазин косметики APEX', 'Косметика APEX TIERS: оформление профиля, эффекты, питомцы и аксессуары.'],
        '/cases' => ['Сундуки с косметикой APEX', 'Сундуки APEX TIERS и доступные награды.'],
        '/auction' => ['Аукцион питомцев APEX', 'Лоты аукциона питомцев, редкие окрасы и ставки игроков.'],
        '/changelog' => ['Обновления APEX TIERS', 'История изменений сайта и игровых режимов APEX.'],
        '/stats' => ['Статистика Minecraft PvP на APEX', 'Распределение игроков по тирам и статистика тир-тестов APEX TIERS.'],
    ];

    public function handle(): int
    {
        $base = rtrim((string) config('app.frontend_url'), '/');
        $path = $this->option('path') ?: base_path('../frontend/dist/sitemap.xml');
        $directory = dirname($path);

        if (! is_dir($directory)) {
            $this->warn('Нет папки '.$directory.' — фронтенд не собран, пропускаю.');

            return self::SUCCESS;
        }

        $pages = self::PAGES;
        $this->addPublicEntries($pages);
        $template = $directory.'/index.html';

        if (is_file($template)) {
            $this->publishHtml(File::get($template), $directory, $base, $pages);
        }

        $xml = '<?xml version="1.0" encoding="UTF-8"?>'."\n"
            .'<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">'."\n";

        foreach ($pages as $page => $entry) {
            $updated = $entry[2] ?? null;
            $xml .= '  <url><loc>'.htmlspecialchars($base.$page, ENT_XML1).'</loc>'
                .($updated instanceof DateTimeInterface ? '<lastmod>'.$updated->format(DATE_ATOM).'</lastmod>' : '')
                ."</url>\n";
        }

        File::replace($path, $xml."</urlset>\n", 0644);
        $this->info('sitemap: '.count($pages).' адресов → '.$path);

        return self::SUCCESS;
    }

    /** @param array<string, array{0: string, 1: string, 2?: DateTimeInterface|null}> $pages */
    private function addPublicEntries(array &$pages): void
    {
        $news = News::query()
            ->where('is_published', true)
            ->where(fn ($query) => $query->whereNull('published_at')->orWhere('published_at', '<=', now()))
            ->latest('published_at')->limit(500)->get(['id', 'title', 'excerpt', 'body', 'updated_at']);

        foreach ($news as $item) {
            $pages['/news/'.$item->id] = [$item->title, $this->summary($item->excerpt ?: $item->body, 'Новость APEX TIERS.'), $item->updated_at];
        }

        $changes = ChangelogEntry::query()->published()->latest('published_at')
            ->limit(300)->get(['slug', 'title', 'body', 'updated_at']);

        foreach ($changes as $entry) {
            if ($this->safeSegment($entry->slug)) {
                $pages['/changelog/'.rawurlencode($entry->slug)] = [$entry->title, $this->summary($entry->body, 'Обновление APEX TIERS.'), $entry->updated_at];
            }
        }

        $clans = Clan::query()->where('is_banned', false)->limit(1000)->get(['id', 'name', 'tag', 'description', 'updated_at']);

        foreach ($clans as $clan) {
            $name = str_replace(' ', '_', $clan->name);
            $segment = $this->safeSegment($name) && ! ctype_digit($name) ? $name : (string) $clan->id;
            $pages['/clan/'.rawurlencode($segment)] = ["[{$clan->tag}] {$clan->name} — клан Minecraft PvP", $this->summary($clan->description, 'Состав и результаты клана на APEX TIERS.'), $clan->updated_at];
        }
    }

    private function safeSegment(string $segment): bool
    {
        return $segment !== '.' && $segment !== '..' && preg_match('/\A[\p{L}\p{M}\p{N}_.~-]+\z/u', $segment) === 1;
    }

    private function summary(?string $value, string $fallback): string
    {
        $text = Str::squish(strip_tags(html_entity_decode($value ?? '', ENT_QUOTES | ENT_HTML5, 'UTF-8')));

        return $text === '' ? $fallback : Str::limit($text, 155);
    }

    /** @param array<string, array{0: string, 1: string, 2?: DateTimeInterface|null}> $pages */
    private function publishHtml(string $template, string $directory, string $base, array $pages): void
    {
        $name = '.apex-seo-'.Str::random(16);
        $temporary = $directory.'/'.$name;
        $current = $directory.'/seo';
        $previous = $temporary.'.previous';
        File::makeDirectory($temporary, 0755);

        try {
            foreach ($pages as $page => [$title, $description]) {
                $filename = $page === '/' ? $temporary.'/home.html' : $temporary.rawurldecode($page).'/index.html';
                File::ensureDirectoryExists(dirname($filename), 0755);
                File::put($filename, $this->render($template, $title, $description, $base.$page));
            }

            File::put($temporary.'/unindexed.html', $this->render($template, 'APEX TIERS', '', null));

            if (is_dir($current) && ! rename($current, $previous)) {
                throw new RuntimeException('Не удалось сохранить прежние SEO-страницы.');
            }

            if (! rename($temporary, $current)) {
                if (is_dir($previous)) {
                    rename($previous, $current);
                }

                throw new RuntimeException('Не удалось опубликовать SEO-страницы.');
            }

            if (is_dir($previous)) {
                File::deleteDirectory($previous);
            }
        } finally {
            if (is_dir($temporary)) {
                File::deleteDirectory($temporary);
            }
        }
    }

    private function render(string $template, string $title, string $description, ?string $url): string
    {
        $documentTitle = $url === null ? e($title) : e($title.' · APEX TIERS');
        $canonical = $url === null ? '' : '<link rel="canonical" href="'.e($url).'" data-apex-seo>';
        $robots = $url === null ? 'noindex, follow' : 'index, follow, max-image-preview:large';
        $replacements = [
            '/<title>.*?<\/title>/s' => '<title>'.$documentTitle.'</title>',
            '/<link rel="canonical"[^>]*>/' => $canonical,
            '/<meta name="robots"[^>]*>/' => '<meta name="robots" content="'.$robots.'">',
            '/<meta name="description"[^>]*>/' => '<meta name="description" content="'.e($description).'">',
            '/<meta property="og:title"[^>]*>/' => '<meta property="og:title" content="'.$documentTitle.'">',
            '/<meta property="og:description"[^>]*>/' => '<meta property="og:description" content="'.e($description).'">',
            '/<meta property="og:url"[^>]*>/' => $url === null ? '' : '<meta property="og:url" content="'.e($url).'">',
            '/<div id="app"><\/div>/' => $url === null ? '<div id="app"></div>' : '<div id="app"><main><h1>'.e($title).'</h1><p>'.e($description).'</p></main></div>',
        ];

        foreach ($replacements as $pattern => $replacement) {
            $template = preg_replace_callback($pattern, static fn () => $replacement, $template, 1);
        }

        return $template;
    }
}
