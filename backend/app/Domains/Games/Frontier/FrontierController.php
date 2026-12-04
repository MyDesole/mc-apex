<?php

namespace App\Domains\Games\Frontier;

use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Validation\Rule;

final class FrontierController
{
    public function show(Request $request, FrontierCampaign $campaign): JsonResponse
    {
        return response()->json($campaign->run($request->user())['view']);
    }

    public function act(Request $request, FrontierCampaign $campaign): JsonResponse
    {
        $action = $request->input('action');
        $data = $request->validate([
            'action' => ['required', Rule::in(['order', 'remove', 'open', 'close', 'note', 'share', 'offer', 'release', 'create', 'join', 'sponsor'])],
            'week' => 'required|integer|between:0,1',
            'day' => 'required|integer|between:0,6',
            'target' => ['required_if:action,order,open,close,note,share,offer,release', 'integer', 'between:0,14'],
            'kind' => ['required_if:action,order,create,offer,sponsor', 'string', 'max:20'],
            'id' => ['required_if:action,remove,join', 'integer', 'min:1'],
            'open' => ['required_if:action,open', 'boolean'],
            'operation' => 'sometimes|boolean',
            'text' => $action === 'create'
                ? ['required', 'string', 'min:2', 'max:24', 'regex:/^[\pL\pN -]+$/u']
                : 'required_if:action,note|string|max:120',
        ]);
        foreach (['week', 'day', 'target', 'id'] as $key) {
            if (isset($data[$key])) {
                $data[$key] = (int) $data[$key];
            }
        }
        foreach (['open', 'operation'] as $key) {
            if (isset($data[$key])) {
                $data[$key] = $request->boolean($key);
            }
        }

        $result = $campaign->run($request->user(), $data);

        return response()->json($result['error'] ? ['message' => $result['error'], 'campaign' => $result['view']] : $result['view'], $result['error'] ? 422 : 200);
    }
}
