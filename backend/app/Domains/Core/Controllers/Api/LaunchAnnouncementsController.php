<?php

namespace App\Domains\Core\Controllers\Api;

use App\Domains\Core\Services\LaunchAnnouncements;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class LaunchAnnouncementsController extends Controller
{
    public function index(Request $request, LaunchAnnouncements $launch): JsonResponse
    {
        return response()->json(['announcement' => $launch->current($request->user(), LaunchAnnouncements::identity($request))]);
    }

    public function acknowledge(Request $request, LaunchAnnouncements $launch): JsonResponse
    {
        $data = $request->validate(['kind' => ['required', 'in:feed,winter']]);
        $launch->acknowledge($request->user(), LaunchAnnouncements::identity($request), $data['kind']);

        return response()->json(['acknowledged' => true]);
    }
}
