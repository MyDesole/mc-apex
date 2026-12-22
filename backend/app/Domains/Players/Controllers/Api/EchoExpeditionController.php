<?php

namespace App\Domains\Players\Controllers\Api;

use App\Domains\Players\Services\EchoExpeditionService;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Validation\Rule;

final class EchoExpeditionController extends Controller
{
    public function index(Request $r, EchoExpeditionService $s): JsonResponse
    {
        return response()->json($s->index($r->user()));
    }

    public function open(Request $r, EchoExpeditionService $s): JsonResponse
    {
        $v = $r->validate(['mission' => ['required', Rule::in(array_keys(app(EchoExpeditionService::class)->maps()))]]);

        return response()->json($s->open($r->user(), $v['mission']));
    }

    public function command(Request $r, EchoExpeditionService $s): JsonResponse
    {
        $v = $r->validate(['mission' => ['required', Rule::in(array_keys(app(EchoExpeditionService::class)->maps()))], 'revision' => ['required', 'integer', 'min:0'], 'request_id' => ['required', 'uuid'], 'commands' => ['required', 'array', 'min:1', 'max:24'], 'commands.*' => ['required', Rule::in(['up', 'right', 'down', 'left', 'shift', 'pulse', 'interact', 'wait', 'rescue', 'explore', 'anchor', 'strike', 'ward', 'dodge', 'switch'])]]);

        return response()->json($s->command($r->user(), $v['mission'], $v['revision'], $v['request_id'], $v['commands']));
    }
}
