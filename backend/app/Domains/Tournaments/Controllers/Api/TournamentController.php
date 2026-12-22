<?php

namespace App\Domains\Tournaments\Controllers\Api;

use App\Domains\Tournaments\Models\Tournament;
use App\Domains\Tournaments\Models\TournamentParticipant;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;

class TournamentController extends Controller
{
    public function index(Request $request): JsonResponse
    {
        $query = Tournament::query()
            ->with([
                'creator:id,username,avatar',
                // Первые участники — стопкой аватарок на карточке турнира
                'participants' => fn ($q) => $q->where('status', 'approved')->orderBy('id')->limit(5),
                'participants.user:id,username,avatar',
                'participants.clan:id,name,tag,banner_color,avatar',
            ])
            ->withCount([
                'participants',
                'participants as approved_count' => fn ($q) => $q->where('status', 'approved'),
            ]);

        if ($search = $request->query('search')) {
            $query->where('name', 'like', "%{$search}%");
        }

        if ($type = $request->query('type')) {
            $query->where('type', $type);
        }

        if ($status = $request->query('status')) {
            $query->where('status', $status);
        }

        // Сначала то, где можно участвовать или смотреть: регистрация, идёт, потом остальное
        $tournaments = $query
            ->orderByRaw("case status when 'registration' then 0 when 'ongoing' then 1 when 'completed' then 2 else 3 end")
            ->orderByDesc('created_at')
            ->paginate(12);

        return response()->json($tournaments);
    }

    public function show(Request $request, Tournament $tournament): JsonResponse
    {
        $tournament->load([
            'creator:id,username,avatar',
            'participants.user:id,username,avatar,tier,bridge_primary,bridge_rank_id,profile_mode,name_effect,chat_bubble,profile_title,name_icon',
            'participants.clan:id,name,tag,banner_color,avatar',
            'matches.participant1.user:id,username,avatar',
            'matches.participant1.clan:id,name,tag,banner_color,avatar',
            'matches.participant2.user:id,username,avatar',
            'matches.participant2.clan:id,name,tag,banner_color,avatar',
        ]);

        $me = $request->user();

        $myParticipation = null;
        if ($me) {
            $myParticipation = TournamentParticipant::where('tournament_id', $tournament->id)
                ->where(function ($q) use ($me) {
                    $q->where('user_id', $me->id);
                    if ($me->clanMember) {
                        $q->orWhere('clan_id', $me->clanMember->clan_id);
                    }
                })
                ->first();
        }

        // Чемпион — победитель финала (матч без следующего)
        $final = $tournament->matches->first(fn ($m) => $m->next_match_id === null && $m->winner_id);
        $champion = $final ? $tournament->participants->firstWhere('id', $final->winner_id) : null;

        $tournament->setAttribute('champion', $champion?->user
            ? ['id' => $champion->user->id, 'username' => $champion->user->username, 'avatar_url' => $champion->user->avatar_url]
            : ($champion?->clan ? ['clan_id' => $champion->clan->id, 'name' => $champion->clan->name, 'tag' => $champion->clan->tag, 'avatar_url' => $champion->clan->avatar_url] : null));

        return response()->json([
            'tournament' => $tournament,
            'my_participation' => $myParticipation,
            'registration_open' => $tournament->isRegistrationOpen(),
        ]);
    }

    public function register(Request $request, Tournament $tournament): JsonResponse
    {
        abort_if(! $tournament->isRegistrationOpen(), 422, 'Регистрация закрыта.');

        $user = $request->user();

        // Проверка по тиру.
        // S+ обязан быть в списке: раньше его там не было, array_search
        // возвращал false, и S+ обходил любые ограничения.
        if ($tournament->min_tier || $tournament->max_tier) {
            $order = ['E', 'D', 'C', 'B', 'A', 'S', 'S+'];

            $userIdx = array_search($user->tier, $order, true);

            abort_if($userIdx === false, 422, 'Неизвестный тир игрока.');

            if ($tournament->min_tier) {
                $minIdx = array_search($tournament->min_tier, $order, true);
                abort_if(
                    $minIdx === false || $userIdx < $minIdx,
                    422,
                    "Нужен тир {$tournament->min_tier} или выше."
                );
            }

            if ($tournament->max_tier) {
                $maxIdx = array_search($tournament->max_tier, $order, true);
                abort_if(
                    $maxIdx === false || $userIdx > $maxIdx,
                    422,
                    "Нужен тир {$tournament->max_tier} или ниже."
                );
            }
        }

        // Клановый турнир: без клана заявка создавала участника
        // с user_id = null и clan_id = null — «фантомный» слот в сетке.
        if ($tournament->type === 'clan') {
            abort_if(! $user->clanMember, 422, 'Нужно состоять в клане.');
        }

        // проверка на дубликат
        $existing = TournamentParticipant::where('tournament_id', $tournament->id)
            ->where(function ($q) use ($user) {
                $q->where('user_id', $user->id);
                if ($user->clanMember) {
                    $q->orWhere('clan_id', $user->clanMember->clan_id);
                }
            })
            ->first();

        abort_if($existing, 422, 'Вы уже зарегистрированы.');

        // проверка лимита
        $approvedCount = $tournament->approvedParticipants()->count();
        abort_if($approvedCount >= $tournament->max_participants, 422, 'Турнир заполнен.');

        $participant = TournamentParticipant::create([
            'tournament_id' => $tournament->id,
            'user_id' => $tournament->type === 'solo' ? $user->id : null,
            'clan_id' => $tournament->type === 'clan' ? $user->clanMember?->clan_id : null,
            'status' => 'pending',
        ]);

        return response()->json(['participant' => $participant], 201);
    }

    public function withdraw(Request $request, Tournament $tournament): JsonResponse
    {
        $user = $request->user();

        $participant = TournamentParticipant::where('tournament_id', $tournament->id)
            ->where(function ($q) use ($user) {
                $q->where('user_id', $user->id);
                if ($user->clanMember) {
                    $q->orWhere('clan_id', $user->clanMember->clan_id);
                }
            })
            ->firstOrFail();

        abort_if($participant->status === 'approved', 422, 'Нельзя снять заявку после одобрения.');

        $participant->delete();

        return response()->json(['ok' => true]);
    }
}
