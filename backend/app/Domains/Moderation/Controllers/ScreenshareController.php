<?php

namespace App\Domains\Moderation\Controllers;

use App\Domains\Discord\Services\DiscordLinks;
use App\Domains\Moderation\Models\ScreenshareCheck;
use App\Domains\Moderation\Services\PunishmentException;
use App\Domains\Moderation\Services\PunishmentService;
use App\Domains\Moderation\Services\ScreenshareService;
use App\Domains\Users\Models\User;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Validation\Rule;

final class ScreenshareController
{
    public function __construct(private readonly ScreenshareService $checks, private readonly PunishmentService $players) {}

    public function index(Request $request): JsonResponse
    {
        $request->validate(['status' => ['sometimes', 'in:open']]);
        if ($request->routeIs('site.screenshares.*')) {
            $actor = $request->user();
            $this->checks->authorize($actor);

            return response()->json(['checks' => ScreenshareCheck::with(['suspect', 'requester', 'checker'])
                ->when($actor->role !== 'admin', fn ($query) => $query->where(fn ($visible) => $visible
                    ->where('checker_id', $actor->id)->orWhere('status', 'requested')))
                ->orderByDesc('id')->limit(100)->get()->map($this->checks->present(...))]);
        }

        return response()->json(['checks' => $this->checks->listing()]);
    }

    public function show(Request $request, ScreenshareCheck $check): JsonResponse
    {
        $this->checks->expire();
        $check->refresh();
        if ($request->routeIs('site.screenshares.*')) {
            $this->checks->authorize($request->user());
        }
        $data = ['check' => $this->checks->present($check)];
        if ($request->routeIs('site.screenshares.*')) {
            $data['messages'] = $this->checks->messages($check, $request->user());
        }

        return response()->json($data);
    }

    public function store(Request $request): JsonResponse
    {
        $data = $request->validate([
            'requested_by' => ['required', 'string', 'max:64'],
            'suspect' => ['required', 'string', 'max:64'], 'reason' => ['required', 'string', 'max:1000'],
        ]);

        return response()->json(['check' => $this->checks->present($this->checks->request(
            $this->players->findPlayer($data['requested_by']), $this->players->findPlayer($data['suspect']), $data['reason'],
        ))]);
    }

    public function direct(Request $request): JsonResponse
    {
        $data = $request->validate([
            'suspect' => ['required', 'string', 'max:64'], 'reason' => ['required', 'string', 'max:1000'],
        ]);

        return response()->json(['check' => $this->checks->present($this->checks->direct(
            $this->actor($request), $this->players->findPlayer($data['suspect']), $data['reason'],
        ))]);
    }

    public function claim(Request $request, ScreenshareCheck $check): JsonResponse
    {
        return response()->json(['check' => $this->checks->present($this->checks->claim($check, $this->actor($request), $this->source($request)))]);
    }

    public function release(Request $request, ScreenshareCheck $check): JsonResponse
    {
        return response()->json(['check' => $this->checks->present($this->checks->release($check, $this->actor($request), $this->source($request)))]);
    }

    public function result(Request $request, ScreenshareCheck $check): JsonResponse
    {
        $actor = $this->actor($request);
        $data = $request->validate([
            'result' => ['required', Rule::in(['clean', 'cheats', 'refuse'])],
            'comment' => ['required_if:result,cheats,refuse', 'nullable', 'string', 'max:1000'],
        ]);

        return response()->json(['check' => $this->checks->present($this->checks->finish(
            $check, $actor, $this->source($request), $data['result'], $data['comment'] ?? null,
        ))]);
    }

    public function status(Request $request, ScreenshareCheck $check): JsonResponse
    {
        $data = $request->validate([
            'change' => ['required', Rule::in(['waiting_match', 'frozen', 'suspect_left', 'suspect_returned', 'code_received'])],
        ]);

        return response()->json(['check' => $this->checks->present($this->checks->status($check, $data['change']))]);
    }

    public function message(Request $request, ScreenshareCheck $check): JsonResponse
    {
        $source = $this->source($request);
        $actor = $source === 'game' ? null : $this->actor($request);
        $data = $request->validate([
            'text' => ['required', 'string', 'max:400'],
            'discord_message_id' => ['nullable', 'string', DiscordLinks::ID_PATTERN],
            'from' => [$source === 'game' ? 'required' : 'prohibited', 'in:suspect'],
        ]);

        return response()->json(['message' => $this->checks->message(
            $check, $actor, $source, $source === 'game' ? 'suspect' : 'checker', $data['text'], $data['discord_message_id'] ?? null,
        )]);
    }

    private function actor(Request $request): User
    {
        $game = $this->source($request) === 'game';
        $field = $game ? 'actor_minecraft_username' : 'actor_discord_id';
        $rules = $game ? ['required', 'string', 'max:64'] : ['required', 'string', DiscordLinks::ID_PATTERN];
        $data = $request->validate([$field => $rules]);
        $actor = User::where($game ? 'minecraft_username' : 'discord_id', $data[$field])->first();
        if (! $actor) {
            throw new PunishmentException(403, 'not_linked', 'Аккаунт не привязан к сайту.');
        }
        $this->checks->authorize($actor);

        return $actor;
    }

    private function source(Request $request): string
    {
        return $request->routeIs('game.screenshares.*') ? 'game' : 'discord';
    }
}
