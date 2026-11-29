<?php

namespace App\Domains\Players\Controllers\Api;

use App\Domains\Players\Services\EchoAdventureService;
use App\Domains\Players\Services\EchoChronicleService;
use App\Domains\Players\Support\EchoSeason;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Validation\Rule;

final class EchoAdventureController extends Controller
{
    public function show(Request $r, EchoAdventureService $s): JsonResponse
    {
        return response()->json($s->state($r->user()));
    }

    public function start(Request $r, EchoAdventureService $s): JsonResponse
    {
        return response()->json($s->start($r->user()));
    }

    public function visit(Request $r, EchoAdventureService $s): JsonResponse
    {
        $v = $r->validate(['place' => ['required', Rule::in(EchoSeason::PLACES)]]);

        return response()->json($s->visit($r->user(), $v['place']));
    }

    public function act(Request $r, EchoAdventureService $s): JsonResponse
    {
        $v = $r->validate(['action' => ['required', Rule::in(['intro', 'collect', 'complete'])], 'chapter' => ['required', 'integer', 'between:1,10'], 'key' => ['nullable', 'string', 'max:40'], 'choice' => ['nullable', 'string', 'max:24'], 'ending' => ['nullable', Rule::in(array_keys(EchoSeason::endings()))], 'confirmation' => ['nullable', 'string', 'max:80']]);

        return response()->json($s->act($r->user(), $v));
    }

    public function side(Request $r, EchoAdventureService $s): JsonResponse
    {
        $v = $r->validate(['quest' => ['required', Rule::in(array_keys(EchoSeason::quests()))], 'step' => ['required', 'integer', 'between:0,2']]);

        return response()->json($s->side($r->user(), $v['quest'], $v['step']));
    }

    public function scene(Request $r, EchoAdventureService $s): JsonResponse
    {
        $v = $r->validate(['chapter' => ['required', 'integer', 'between:1,10'], 'part' => ['required', Rule::in(['intro', 'outro', 'side', 'epilogue', 'release', 'encounter'])], 'choice' => ['nullable', 'string', 'max:24'], 'ending' => ['nullable', Rule::in(array_keys(EchoSeason::endings()))], 'key' => ['nullable', 'string', 'max:40'], 'quest' => ['nullable', Rule::in(array_keys(EchoSeason::quests()))], 'step' => ['nullable', 'integer', 'between:0,2']]);

        return response()->json($s->scene($r->user(), $v));
    }

    public function activity(Request $r, EchoAdventureService $s): JsonResponse
    {
        $v = $r->validate(['kind' => ['required', Rule::in(['main', 'side'])], 'key' => ['required', 'string', 'max:40'], 'chapter' => ['required', 'integer', 'between:1,10'], 'step' => ['nullable', 'integer', 'between:0,2'], 'answers' => ['required', 'array', 'min:1', 'max:6'], 'answers.*' => ['required', 'string', 'max:32', 'distinct']]);

        return response()->json($s->activity($r->user(), $v));
    }

    public function conversation(Request $r, EchoAdventureService $s, EchoChronicleService $chronicle): JsonResponse
    {
        $v = $r->validate(['key' => ['required', 'string', 'max:24'], 'choice' => ['required', 'string', 'max:24']]);
        $chronicle->choose($r->user(), $v['key'], $v['choice']);

        return response()->json($s->state($r->user()));
    }

    public function release(Request $r, EchoAdventureService $s): JsonResponse
    {
        return response()->json($s->release($r->user()));
    }
}
