<?php

namespace App\Domains\Players\Controllers\Api;

use App\Domains\Players\Services\EchoQuarterService;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Validation\Rule;

final class EchoQuarterController extends Controller
{
    public function show(Request $r, EchoQuarterService $service): JsonResponse
    {
        return response()->json($service->state($r->user()));
    }

    public function act(Request $r, EchoQuarterService $service): JsonResponse
    {
        $v = $r->validate(['revision' => ['required', 'integer', 'min:0'], 'request_id' => ['required', 'uuid'], 'action' => ['required', Rule::in(['visit', 'turn', 'pump', 'choose'])], 'place' => ['required_if:action,visit', 'string', Rule::in(['dock', 'post', 'pump', 'garden', 'bell'])], 'cell' => ['required_if:action,turn', 'integer', 'between:0,8'], 'choice' => ['required_if:action,choose', Rule::in(['beacon', 'shelter'])]]);

        return response()->json($service->act($r->user(), $v));
    }
}
