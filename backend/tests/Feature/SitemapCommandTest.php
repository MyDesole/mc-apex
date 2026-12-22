<?php

namespace Tests\Feature;

use App\Domains\News\Models\News;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\File;
use Illuminate\Support\Str;
use Tests\TestCase;

class SitemapCommandTest extends TestCase
{
    use RefreshDatabase;

    public function test_it_generates_canonical_html_and_removes_unpublished_pages(): void
    {
        config(['app.frontend_url' => 'https://mc-apex.ru']);
        $article = News::create([
            'title' => 'PvP <турнир>', 'slug' => 'pvp-event', 'body' => 'Новая арена',
            'is_published' => true, 'published_at' => now(), 'author_id' => User::factory()->create()->id,
        ]);
        $directory = sys_get_temp_dir().'/apex-seo-'.Str::random(12);
        File::makeDirectory($directory);
        File::put($directory.'/index.html', '<html><head><title>Главная</title><link rel="canonical" href="https://mc-apex.ru/"><meta name="robots" content="index, follow"><meta property="og:url" content="https://mc-apex.ru/"></head><body><div id="app"></div><script src="/assets/index-test.js"></script></body></html>');

        try {
            $this->artisan('sitemap:generate', ['--path' => $directory.'/sitemap.xml'])->assertSuccessful();
            $path = $directory.'/seo/news/'.$article->id.'/index.html';
            $html = File::get($path);
            self::assertStringContainsString('https://mc-apex.ru/news/'.$article->id.'" data-apex-seo', $html);
            self::assertStringContainsString('<h1>PvP &lt;турнир&gt;</h1>', $html);
            self::assertStringContainsString('/assets/index-test.js', $html);
            self::assertStringContainsString('/players</loc>', File::get($directory.'/sitemap.xml'));
            $fallback = File::get($directory.'/seo/unindexed.html');
            self::assertStringContainsString('noindex, follow', $fallback);
            self::assertStringNotContainsString('rel="canonical"', $fallback);

            $article->update(['is_published' => false]);
            $this->artisan('sitemap:generate', ['--path' => $directory.'/sitemap.xml'])->assertSuccessful();
            self::assertFileDoesNotExist($path);
            self::assertStringNotContainsString('/news/'.$article->id.'</loc>', File::get($directory.'/sitemap.xml'));
        } finally {
            File::deleteDirectory($directory);
        }
    }
}
