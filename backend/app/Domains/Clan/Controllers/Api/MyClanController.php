<?php

namespace App\Domains\Clan\Controllers\Api;

use App\Domains\Clan\Models\ClanWar;
use App\Domains\Clan\Services\ClanBoostService;
use App\Domains\Clan\Services\ClanCoutureService;
use App\Domains\Clan\Services\ClanFreezeService;
use App\Domains\Clan\Services\ClanOverviewService;
use App\Domains\Clan\Services\ClanTreasuryService;
use App\Domains\Clan\Support\ClanLevel;
use App\Domains\Clan\Support\ClanStyle;
use App\Domains\Shop\Services\ShopService;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Validation\Rule;
use Illuminate\Validation\ValidationException;
use RuntimeException;
use Symfony\Component\HttpKernel\Exception\HttpExceptionInterface;

class MyClanController extends Controller
{
    public function thaw(Request $request, ClanFreezeService $freeze): JsonResponse
    {
        $clan = $freeze->thaw($request->user(), $request->user()->clanMember->clan_id);

        return response()->json(['clan' => $clan, 'message' => 'Клан разморожен. Отметьтесь в течение недели.']);
    }

    /**
     * Дашборд моего клана — всё сразу.
     */
    public function index(Request $request): JsonResponse
    {
        $membership = $request->user()->clanMember;

        if (! $membership) {
            return response()->json(['clan' => null]);
        }

        app(ClanFreezeService::class)->freezeDue($membership->clan_id);
        $clan = $membership->clan()->withCount('members')->first();

        return response()->json([
            'clan' => $clan,
            'my_role' => $membership->role,
            'my_permissions' => [
                'news' => $membership->can('news'),
                'forum' => $membership->can('forum'),
                'applications' => $membership->can('applications'),
                'wars' => $membership->can('wars'),
                'resources' => $membership->can('resources'),
                'roles' => $membership->role === 'leader',
                'kick' => $membership->role === 'leader',
                'edit_clan' => $membership->role === 'leader',
            ],
            'stats' => [
                'members' => $clan->members_count,
                'power' => (int) $clan->power,
                'wins' => (int) $clan->wins,
                'losses' => (int) $clan->losses,
                'applications' => $clan->applications()->count(),
                // Группировка обязательна: без неё AND/OR давал
                // «challenger = X OR (opponent = X AND status IN ...)»
                // и активными считались все войны, где клан — challenger.
                'wars_active' => ClanWar::whereIn('status', ['pending', 'accepted'])
                    ->where(function ($q) use ($clan) {
                        $q->where('challenger_clan_id', $clan->id)
                            ->orWhere('opponent_clan_id', $clan->id);
                    })
                    ->count(),
                'forum_topics' => $clan->forumTopics()->count(),
                'resources' => $clan->resources()->count(),
            ],
            // Купленное оформление подсветки: лидер выбирает из него
            'highlight_styles' => ShopService::clanHighlightStyles($request->user()),
        ]);
    }

    /** Вкладка «Обзор»: объявление, отметки, уровень, цели, лента. */
    public function overview(Request $request, ClanOverviewService $overview): JsonResponse
    {
        return response()->json($overview->overview($request->user()->clanMember));
    }

    /** Ежедневная отметка участника — опыт для уровня клана. */
    public function checkIn(Request $request, ClanOverviewService $overview): JsonResponse
    {
        $user = $request->user();

        try {
            $result = $overview->checkIn($user, $user->clanMember->clan);
        } catch (RuntimeException $e) {
            return response()->json(['message' => $e->getMessage()], 422);
        }

        $message = "Отметка засчитана: +{$result['xp']} опыта клану";
        $message .= $result['coins'] > 0 ? " и +{$result['coins']} ApexCoin в казну." : '.';

        if ($result['level_up']) {
            $message .= " Клан достиг {$result['level']['level']} уровня!";
        }

        return response()->json([
            'message' => $message,
            ...$result,
        ]);
    }

    /** Объявление клана: пишут лидер и те, кому можно публиковать новости. */
    public function updateMotd(Request $request, ClanOverviewService $overview): JsonResponse
    {
        $data = $request->validate([
            'text' => ['nullable', 'string', 'max:'.ClanOverviewService::MOTD_MAX],
        ]);

        return response()->json([
            'motd' => $overview->updateMotd($request->user()->clanMember, $data['text'] ?? null),
        ]);
    }

    /** Сводка для меню сайта: отметка, войны, заявки. */
    public function pulse(Request $request, ClanOverviewService $overview): JsonResponse
    {
        return response()->json($overview->pulse($request->user()->clanMember));
    }

    /** Казна клана: баланс, вкладчики и история. */
    public function treasury(Request $request, ClanTreasuryService $treasury): JsonResponse
    {
        return response()->json($treasury->overview($request->user()->clanMember->clan));
    }

    /* ----------------------------- Оформление, бусты, цели ----------------------------- */

    /** Оформление клана: текущие значения и каталог (что открыто на уровне клана). */
    public function style(Request $request): JsonResponse
    {
        $clan = $request->user()->clanMember->clan;
        $level = (int) (ClanLevel::sync($clan)->level ?: 1);

        return response()->json([
            'level' => $level,
            'current' => ClanStyle::payload($clan),
            'catalog' => ClanStyle::catalog($level),
            'premium' => ClanCoutureService::catalog($clan),
            'balance' => (int) $request->user()->apex_coins,
        ]);
    }

    /** Сохранить оформление и набор: только лидер. */
    public function updateStyle(Request $request): JsonResponse
    {
        $membership = $request->user()->clanMember;
        abort_unless($membership->role === 'leader', 403, 'Оформление клана меняет только лидер.');

        $clan = $membership->clan;

        $data = $request->validate([
            'motto' => ['nullable', 'string', 'max:'.ClanStyle::MOTTO_MAX],
            'emblem' => ['nullable', 'string', Rule::in(array_keys(ClanStyle::EMBLEMS))],
            'theme' => ['nullable', 'string', Rule::in(array_keys(ClanStyle::THEMES))],
            'tag_color' => ['nullable', 'string', 'regex:/^#[0-9a-fA-F]{6}$/'],
            'recruit_text' => ['nullable', 'string', 'max:'.ClanStyle::RECRUIT_MAX],
            'min_rating' => ['nullable', 'integer', 'min:0', 'max:100000'],
        ], [
            'tag_color.regex' => 'Цвет тега — в формате #RRGGBB.',
        ]);

        $level = (int) ($clan->level ?: 1);
        $locked = ClanStyle::locked($data, $level);

        if ($locked) {
            throw ValidationException::withMessages(array_map(fn ($m) => [$m], $locked));
        }

        $clean = [];
        foreach (['motto', 'emblem', 'theme', 'tag_color', 'recruit_text'] as $field) {
            if (array_key_exists($field, $data)) {
                $value = is_string($data[$field]) ? trim($data[$field]) : $data[$field];
                $clean[$field] = $value === '' ? null : $value;
            }
        }

        if (array_key_exists('min_rating', $data)) {
            $clean['min_rating'] = (int) ($data['min_rating'] ?? 0);
        }

        $clan->update($clean);

        return response()->json([
            'current' => ClanStyle::payload($clan->fresh()),
        ]);
    }

    public function buyCosmetic(Request $request, ClanCoutureService $couture): JsonResponse
    {
        $data = $request->validate(['item' => ['required', 'string', 'max:40']]);
        try {
            $clan = $couture->buy($request->user()->clanMember->clan, $request->user(), $data['item']);
        } catch (RuntimeException $e) {
            if ($e instanceof HttpExceptionInterface) {
                throw $e;
            }

return response()->json(['message' => $e->getMessage()], 422);
        }

        return response()->json(['premium' => $couture::catalog($clan), 'balance' => (int) $request->user()->fresh()->apex_coins, 'current' => ClanStyle::payload($clan)]);
    }

    public function equipCosmetics(Request $request, ClanCoutureService $couture): JsonResponse
    {
        $data = $request->validate(['equipment' => ['required', 'array:banner,crest_effect,finish'], 'equipment.banner' => ['nullable', 'string', 'max:40'], 'equipment.crest_effect' => ['nullable', 'string', 'max:40'], 'equipment.finish' => ['nullable', 'string', 'max:40']]);
        $clan = $couture->equip($request->user()->clanMember->clan, $request->user(), $data['equipment']);

        return response()->json(['current' => ClanStyle::payload($clan), 'premium' => $couture::catalog($clan)]);
    }

    /** Бусты за казну: каталог и действующие. */
    public function boosts(Request $request, ClanBoostService $boosts): JsonResponse
    {
        $clan = $request->user()->clanMember->clan;

        return response()->json(['boosts' => $boosts->state($clan), 'treasury' => (int) $clan->treasury]);
    }

    /** Купить буст из казны: только лидер. */
    public function buyBoost(Request $request, string $boost, ClanBoostService $boosts): JsonResponse
    {
        $membership = $request->user()->clanMember;
        abort_unless($membership->role === 'leader', 403, 'Бусты покупает только лидер.');

        try {
            $state = $boosts->buy($membership->clan, $request->user(), $boost);
        } catch (RuntimeException $e) {
            return response()->json(['message' => $e->getMessage()], 422);
        }

        return response()->json([
            'message' => 'Буст активирован для всего клана.',
            'boosts' => $state,
            'treasury' => (int) $membership->clan->fresh()->treasury,
        ]);
    }

    /** Забрать награду за выполненную цель недели: лидер или офицер. */
    public function claimGoal(Request $request, string $goal, ClanOverviewService $overview): JsonResponse
    {
        $membership = $request->user()->clanMember;
        abort_unless(in_array($membership->role, ['leader', 'officer'], true), 403, 'Награду за цели забирает руководство клана.');

        try {
            $result = $overview->claimGoal($request->user(), $membership->clan, $goal);
        } catch (RuntimeException $e) {
            return response()->json(['message' => $e->getMessage()], 422);
        }

        return response()->json([
            'message' => "Награда получена: +{$result['coins']} ApexCoin в казну клана.",
            ...$result,
        ]);
    }

    /** Взнос участника в казну. */
    public function donate(Request $request, ClanTreasuryService $treasury): JsonResponse
    {
        $data = $request->validate([
            'amount' => ['required', 'integer', 'min:1', 'max:'.ClanTreasuryService::MAX_DONATION],
        ]);

        $user = $request->user();

        try {
            $clan = $treasury->donate($user, (int) $data['amount']);
        } catch (RuntimeException $e) {
            return response()->json(['message' => $e->getMessage()], 422);
        }

        return response()->json([
            'message' => "Вы скинули {$data['amount']} ApexCoin в казну клана.",
            'balance' => (int) $user->fresh()->apex_coins,
            ...$treasury->overview($clan),
        ]);
    }
}
