<?php

namespace App\Domains\Minecraft\Services;

use Illuminate\Http\Request;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\DB;

class LauncherDownloadService
{
    public function release(): array
    {
        $path = realpath(config('services.launcher.installer_path', base_path('../frontend/dist/launcher/APEX-Launcher-Setup.exe')));
        abort_unless($path && is_file($path) && preg_match('/^APEX-(?:Launcher|Client)-Setup-(\d+\.\d+\.\d+)-x64\.exe$/', basename($path), $matches), 503, 'Установщик временно недоступен');

        return ['version' => $matches[1], 'url' => '/launcher/releases/'.basename($path)];
    }

    public function visitor(Request $request): string
    {
        if ($request->user()) {
            return hash_hmac('sha256', 'user:'.$request->user()->id, config('app.key'));
        }
        $cookie = $request->cookie('apex_launcher_visitor');

        return is_string($cookie) && preg_match('/^[a-f0-9]{64}$/', $cookie)
            ? $cookie
            : hash_hmac('sha256', 'guest:'.$request->ip().'|'.mb_substr($request->userAgent() ?? '', 0, 500), config('app.key'));
    }

    public function record(Request $request, string $version, string $visitor): void
    {
        if ($request->isMethod('HEAD') || $request->hasHeader('Range')) {
            return;
        }
        $guest = $request->cookie('apex_launcher_visitor');
        if ($request->user() && is_string($guest) && $guest !== $visitor && preg_match('/^[a-f0-9]{64}$/', $guest)) {
            DB::transaction(function () use ($request, $guest, $visitor): void {
                foreach (DB::table('launcher_downloads')->where('visitor_hash', $guest)->whereNull('user_id')->lockForUpdate()->get() as $row) {
                    $existing = DB::table('launcher_downloads')->where('visitor_hash', $visitor)->where('version', $row->version)->lockForUpdate()->first();
                    if ($existing) {
                        DB::table('launcher_downloads')->where('id', $existing->id)->update(['download_count' => max($existing->download_count, $row->download_count), 'first_downloaded_at' => min($existing->first_downloaded_at, $row->first_downloaded_at), 'last_downloaded_at' => max($existing->last_downloaded_at, $row->last_downloaded_at)]);
                        DB::table('launcher_downloads')->where('id', $row->id)->delete();
                    } else {
                        DB::table('launcher_downloads')->where('id', $row->id)->update(['visitor_hash' => $visitor, 'user_id' => $request->user()->id]);
                    }
                }
            });
        }
        $inserted = DB::table('launcher_downloads')->insertOrIgnore([
            'visitor_hash' => $visitor,
            'user_id' => $request->user()?->id,
            'version' => $version,
            'download_count' => 1,
            'first_downloaded_at' => now(),
            'last_downloaded_at' => now(),
        ]);
        if (! $inserted) {
            DB::table('launcher_downloads')->where('visitor_hash', $visitor)->where('version', $version)
                ->where('last_downloaded_at', '<=', now()->subMinutes(10))
                ->update(['download_count' => DB::raw('download_count + 1'), 'last_downloaded_at' => now()]);
        }
        Cache::forget('launcher.public-downloads');
    }

    public function publicStats(): array
    {
        return Cache::remember('launcher.public-downloads', 15, fn () => [
            'people' => DB::table('launcher_downloads')->distinct()->count('visitor_hash'),
            'downloads' => (int) DB::table('launcher_downloads')->sum('download_count'),
        ]);
    }

    public function adminStats(): array
    {
        return $this->publicStats() + [
            'last_7_days' => DB::table('launcher_downloads')->where('first_downloaded_at', '>=', now()->subDays(7))->distinct()->count('visitor_hash'),
            'started_at' => DB::table('launcher_downloads')->min('first_downloaded_at'),
            'versions' => DB::table('launcher_downloads')->select('version')
                ->selectRaw('COUNT(DISTINCT visitor_hash) AS people, SUM(download_count) AS downloads, MAX(last_downloaded_at) AS latest_download')
                ->groupBy('version')->orderByDesc('latest_download')->get(),
        ];
    }
}
