<?php

namespace App\Domains\Players\Controllers\Api;

use App\Domains\Players\Services\EchoCampaignService;
use App\Domains\Players\Support\EchoStory;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Validation\Rule;

final class EchoCampaignController extends Controller
{
    public function show(Request $request, EchoCampaignService $story): JsonResponse
    {
        return response()->json($story->state($request->user()));
    }

    public function start(Request $request, EchoCampaignService $story): JsonResponse
    {
        return response()->json($story->start($request->user()));
    }

    public function visit(Request $request, EchoCampaignService $story): JsonResponse
    {
        $data = $request->validate(['place' => ['required', Rule::in(EchoStory::PLACES)]]);

        return response()->json($story->visit($request->user(), $data['place']));
    }

    public function act(Request $request, EchoCampaignService $story): JsonResponse
    {
        $data = $request->validate([
            'action' => ['required', Rule::in(['intro', 'collect', 'complete'])],
            'chapter' => ['required', 'integer', 'between:1,6'],
            'key' => ['nullable', 'string', 'max:32'],
            'choice' => ['nullable', Rule::in(['renar', 'lika'])],
        ]);

        return response()->json($story->act($request->user(), $data));
    }

    public function scene(Request $request, EchoCampaignService $story): JsonResponse
    {
        $data = $request->validate([
            'chapter' => ['required', 'integer', 'between:1,6'],
            'part' => ['required', Rule::in(['intro', 'outro', 'epilogue'])],
            'choice' => ['nullable', Rule::in(['renar', 'lika'])],
        ]);

        return response()->json($story->scene($request->user(), $data['chapter'], $data['part'], $data['choice'] ?? null));
    }
}
