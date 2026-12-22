<?php

namespace App\Domains\Minecraft\Controllers\Api;

use App\Domains\Minecraft\Services\LauncherDownloadService;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;

class LauncherDownloadController extends Controller
{
    public function __construct(private readonly LauncherDownloadService $downloads) {}

    public function download(Request $request): RedirectResponse
    {
        abort_unless(config('services.launcher.public_downloads', false), 404);

        $release = $this->downloads->release();
        $visitor = $this->downloads->visitor($request);
        $this->downloads->record($request, $release['version'], $visitor);

        return redirect($release['url'])->header('Cache-Control', 'private, no-store')->withCookie(cookie('apex_launcher_visitor', $visitor, 60 * 24 * 365, '/', null, $request->isSecure(), true, false, 'lax'));
    }

    public function index(): JsonResponse
    {
        abort_unless(config('services.launcher.public_downloads', false), 404);

        return response()->json($this->downloads->publicStats());
    }

    public function admin(): JsonResponse
    {
        return response()->json($this->downloads->adminStats());
    }
}
