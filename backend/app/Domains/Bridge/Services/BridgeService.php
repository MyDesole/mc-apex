<?php

namespace App\Domains\Bridge\Services;

use App\Domains\Bridge\Models\BridgeRank;
use App\Domains\Bridge\Models\BridgeVideoUpload;
use App\Domains\Bridge\Models\BridgeTechnique;
use App\Domains\Bridge\Models\BridgeTechniqueVariant;
use App\Domains\Bridge\Models\UserBridgeTechnique;
use App\Domains\Bridge\Notifications\BridgeSubmissionNotification;
use App\Domains\Bridge\Notifications\BridgeTechniqueReviewedNotification;
use App\Domains\Users\Models\User;
use App\Support\Concerns\AbortsWithMessage;
use Illuminate\Support\Collection;
use Illuminate\Support\Str;

/**
 * Бридж-тесты: виды бриджа, подвиды, заявки игроков и проверка тестером.
 *
 * Механика отличается от обычных тир-тестов: записи в очередь нет — игрок
 * отмечает, что умеет, и прикладывает видео. Тестер проверяет видео, ставит
 * оценки и присваивает звание бриджера.
 */
class BridgeService
{
    use AbortsWithMessage;

    /**
     * Во сколько раз очки рейтинга важнее числа видов при сортировке:
     * больше любого реального числа видов, поэтому виды решают только
     * при равных очках.
     */
    private const TOTAL_WEIGHT = 1000;

    /* ----------------------------- Каталог ----------------------------- */

    /** Активные виды бриджа с подвидами. */
    public function techniques(): Collection
    {
        return BridgeTechnique::query()
            ->where('is_active', true)
            ->with('variants')
            ->orderBy('sort_order')
            ->orderBy('id')
            ->get();
    }

    /** Весь каталог вместе с выключенными видами — для куратора. */
    public function fullCatalog(): Collection
    {
        return BridgeTechnique::query()
            ->with('allVariants')
            ->orderBy('sort_order')
            ->orderBy('id')
            ->get();
    }

    /**
     * Виды бриджа вместе с заявкой игрока.
     *
     * Отдаём весь каталог, а не только заполненные виды: так профиль
     * показывает и то, что игрок ещё не заявил, но может.
     */
    public function forUser(User $user): Collection
    {
        $mine = UserBridgeTechnique::query()
            ->where('user_id', $user->id)
            ->with('technique.variants')
            ->get()
            ->keyBy('technique_id');

        return $this->techniques()->map(fn (BridgeTechnique $technique) => [
            'technique' => $technique,
            'submission' => $mine->get($technique->id),
        ]);
    }

    /** Только подтверждённые виды игрока — они попадают в топ. */
    public function confirmedForUser(User $user): Collection
    {
        return UserBridgeTechnique::query()
            ->where('user_id', $user->id)
            ->where('status', UserBridgeTechnique::STATUS_CONFIRMED)
            ->with('technique.variants')
            ->get();
    }

    /* ----------------------------- Подача ----------------------------- */

    /**
     * Игрок отмечает вид бриджа и прикладывает видео.
     *
     * Повторная подача перезаписывает видео: если тестер отклонил заявку,
     * игрок может прислать новый ролик.
     */
    public function declare(
        User $user,
        int $techniqueId,
        ?string $videoUrl,
        ?string $uploadId = null,
        array $variants = [],
    ): UserBridgeTechnique {
        $technique = BridgeTechnique::query()
            ->where('is_active', true)
            ->find($techniqueId);

        if (! $technique) {
            $this->abortUnprocessable('Такого вида бриджа нет.');
        }

        $existing = UserBridgeTechnique::query()
            ->where('user_id', $user->id)
            ->where('technique_id', $technique->id)
            ->first();

        if ($existing && $existing->isConfirmed() && $existing->retake_pending) {
            $this->abortUnprocessable('Пересдача этого вида уже на проверке.');
        }

        // Видео, загруженное частями: берём путь из завершённой загрузки
        $videoPath = null;

        if ($uploadId !== null) {
            $upload = BridgeVideoUpload::query()
                ->where('uuid', $uploadId)
                ->where('user_id', $user->id)
                ->first();

            if (! $upload) {
                $this->abortUnprocessable('Загрузка видео не найдена.');
            }

            if (! $upload->isCompleted()) {
                $this->abortUnprocessable('Видео ещё не догружено до конца.');
            }

            $videoPath = $upload->path;
        }

        // Пересдача подтверждённого вида: прежняя оценка и подвиды действуют,
        // пока тестер не проверит новое видео
        if ($existing && $existing->isConfirmed()) {
            $existing->update([
                'video_url' => $videoPath ? null : $videoUrl,
                'video_path' => $videoPath,
                'retake_pending' => true,
            ]);

            $this->notifyReviewers($existing);

            return $existing->fresh();
        }

        $submission = UserBridgeTechnique::updateOrCreate(
            ['user_id' => $user->id, 'technique_id' => $technique->id],
            [
                'status' => UserBridgeTechnique::STATUS_DECLARED,
                'video_url' => $videoPath ? null : $videoUrl,
                'video_path' => $videoPath,
                'variants' => $this->normalizeVariants($technique, $variants),
                // Прошлые оценки тестера сбрасываются: видео новое
                'stability' => null,
                'speed' => null,
                'difficulty' => null,
                'score' => null,
                'review_notes' => null,
                'reviewed_by' => null,
                'reviewed_at' => null,
            ],
        );

        $this->notifyReviewers($submission);

        return $submission;
    }

    /**
     * Сообщаем бридж-тестерам и админам: появилась заявка на проверку.
     */
    private function notifyReviewers(UserBridgeTechnique $submission): void
    {
        $submission->loadMissing('technique', 'user');

        $access = \App\Domains\Users\Support\StaffAccess::class;
        $users = User::query();
        $reviewers = $access::enabled()
            ? $access::eligible($users, 'bridge-assess')
            : $users->whereIn('role', User::BRIDGE_TESTER_ROLES);
        $reviewers->get()
            ->each(fn (User $reviewer) => $reviewer->notify(
                new BridgeSubmissionNotification($submission)
            ));
    }

    /** Игрок убирает свою заявку. Подтверждённую убрать нельзя. */
    public function withdraw(User $user, UserBridgeTechnique $submission): void
    {
        if ($submission->user_id !== $user->id) {
            $this->abortForbidden('Это не ваша заявка.');
        }

        if ($submission->isConfirmed()) {
            $this->abortUnprocessable('Подтверждённый вид убрать нельзя.');
        }

        // Своё видео игрок забирает вместе с заявкой
        app(BridgeVideoService::class)->deleteFor($submission);

        $submission->delete();
    }

    /* ----------------------------- Проверка ----------------------------- */

    /** Заявки, ожидающие проверки. */
    public function pending(): Collection
    {
        return UserBridgeTechnique::query()
            ->where(fn ($q) => $q
                ->where('status', UserBridgeTechnique::STATUS_DECLARED)
                ->orWhere('retake_pending', true))
            ->with([
                'user:id,username,avatar,tier,tier_score,bridge_primary,bridge_rank_id,profile_mode,name_effect,chat_bubble,profile_title,name_icon',
                'user.bridgeRank',
                'user.clanMember.clan:id,name,tag,banner_color,frozen_at',
                'technique.variants',
            ])
            ->latest('updated_at')
            ->get();
    }

    /**
     * Тестер подтверждает вид и ставит оценки.
     *
     * @param  array{stability:int, speed:int, difficulty:int, score:int, notes?:?string}  $data
     */
    public function confirm(UserBridgeTechnique $submission, User $reviewer, array $data): UserBridgeTechnique
    {
        $this->assertAwaitingReview($submission);

        $update = [
            'status' => UserBridgeTechnique::STATUS_CONFIRMED,
            'stability' => $data['stability'],
            'speed' => $data['speed'],
            'difficulty' => $data['difficulty'],
            'score' => $data['score'],
            'review_notes' => $data['notes'] ?? null,
            'reviewed_by' => $reviewer->id,
            'reviewed_at' => now(),
            'retake_pending' => false,
        ];

        // Тестер подтверждает свой набор подвидов, если прислал его
        if (array_key_exists('variants', $data) && $data['variants'] !== null) {
            $submission->loadMissing('technique');

            $update['variants'] = $this->normalizeVariants(
                $submission->technique,
                $data['variants'],
            );
        }

        $submission->update($update);

        // Тест проведён — ролик больше не нужен
        app(BridgeVideoService::class)->deleteFor($submission);

        $this->notify($submission->fresh(), true);

        return $submission->fresh();
    }

    /** Тестер отклоняет заявку с причиной. */
    public function reject(UserBridgeTechnique $submission, User $reviewer, ?string $notes): UserBridgeTechnique
    {
        $this->assertAwaitingReview($submission);

        // Отклонена пересдача: прежняя оценка остаётся, новое видео убираем
        if ($submission->retake_pending) {
            $submission->update([
                'retake_pending' => false,
                'review_notes' => $notes,
                'reviewed_by' => $reviewer->id,
                'reviewed_at' => now(),
            ]);

            app(BridgeVideoService::class)->deleteFor($submission);
            $this->notify($submission->fresh(), false);

            return $submission->fresh();
        }

        $submission->update([
            'status' => UserBridgeTechnique::STATUS_REJECTED,
            'review_notes' => $notes,
            'reviewed_by' => $reviewer->id,
            'reviewed_at' => now(),
        ]);

        // Заявка отклонена — видео тоже удаляем, но игрок может прислать новое
        app(BridgeVideoService::class)->deleteFor($submission);

        $this->notify($submission->fresh(), false);

        return $submission->fresh();
    }

    /**
     * Игрок или тестер включает и выключает подвиды заявки.
     *
     * Игрок правит только свою неподтверждённую заявку: после проверки
     * набор зафиксирован тестером.
     */
    public function setVariants(User $actor, UserBridgeTechnique $submission, array $variantIds): UserBridgeTechnique
    {
        $isOwner = $submission->user_id === $actor->id;
        $isReviewer = $actor->isBridgeTester();

        if (! $isOwner && ! $isReviewer) {
            $this->abortForbidden('Это не ваша заявка.');
        }

        if ($isOwner && ! $isReviewer && $submission->isConfirmed()) {
            $this->abortUnprocessable(
                'Заявка уже подтверждена — подвиды зафиксировал тестер.'
            );
        }

        $submission->loadMissing('technique');

        $submission->update([
            'variants' => $this->normalizeVariants($submission->technique, $variantIds),
        ]);

        return $submission->fresh();
    }

    /**
     * Оставляет только подвиды этого вида и убирает дубли.
     *
     * Так чужой подвид из другого вида в заявку не попадёт.
     */
    private function normalizeVariants(?BridgeTechnique $technique, array $ids): array
    {
        if (! $technique) {
            return [];
        }

        $allowed = $technique->allVariants()->pluck('id')->all();

        return array_values(array_unique(array_filter(
            array_map('intval', $ids),
            fn (int $id) => in_array($id, $allowed, true),
        )));
    }

    /** История всех проверок: что и кто проверял. */
    public function history(): Collection
    {
        return UserBridgeTechnique::query()
            ->whereIn('status', [
                UserBridgeTechnique::STATUS_CONFIRMED,
                UserBridgeTechnique::STATUS_REJECTED,
            ])
            ->with([
                'user:id,username,avatar,tier,tier_score,bridge_primary,bridge_rank_id,profile_mode,name_effect,chat_bubble,profile_title,name_icon',
                'user.bridgeRank',
                'technique.variants',
                'reviewer:id,username,avatar',
            ])
            ->latest('reviewed_at')
            ->limit(200)
            ->get();
    }

    private function assertAwaitingReview(UserBridgeTechnique $submission): void
    {
        if ($submission->status !== UserBridgeTechnique::STATUS_DECLARED && ! $submission->retake_pending) {
            $this->abortUnprocessable('Эта заявка уже проверена.');
        }
    }

    private function notify(UserBridgeTechnique $submission, bool $confirmed): void
    {
        $submission->loadMissing('technique', 'user');

        $submission->user?->notify(
            new BridgeTechniqueReviewedNotification($submission, $confirmed)
        );
    }

    /* ----------------------------- Ранги бриджера ----------------------------- */

    /** Все активные звания по возрастанию. */
    public function ranks(): Collection
    {
        return BridgeRank::query()
            ->where('is_active', true)
            ->orderBy('sort_order')
            ->orderBy('id')
            ->get();
    }

    /**
     * Тестер присваивает звание бриджера.
     *
     * null снимает звание: игрок мог перестать играть или потерять уровень.
     */
    public function assignRank(User $player, User $reviewer, ?int $rankId): User
    {
        $rank = null;

        if ($rankId !== null) {
            $rank = BridgeRank::query()->find($rankId);

            if (! $rank) {
                $this->abortUnprocessable('Такого звания нет.');
            }
        }

        $player->update([
            'bridge_rank_id' => $rank?->id,
            'bridge_rank_by' => $rank ? $reviewer->id : null,
            'bridge_rank_at' => $rank ? now() : null,
        ]);

        return $player->fresh();
    }

    /* ----------------------------- Каталог: правки куратора ----------------------------- */

    /**
     * Куратор добавляет вид бриджа.
     *
     * Ключ делаем из названия: по нему потом ищут подвиды и понятно, что это.
     */
    public function createTechnique(string $label, ?string $description = null): BridgeTechnique
    {
        $key = $this->uniqueTechniqueKey($label);

        $max = (int) BridgeTechnique::query()->max('sort_order');

        return BridgeTechnique::create([
            'key' => $key,
            'label' => $label,
            'description' => $description,
            'sort_order' => $max + 1,
            'is_active' => true,
        ]);
    }

    /** Куратор правит вид: название, описание, порядок, видимость. */
    public function updateTechnique(BridgeTechnique $technique, array $data): BridgeTechnique
    {
        $technique->update(array_filter([
            'label' => $data['label'] ?? null,
            'description' => array_key_exists('description', $data) ? $data['description'] : null,
            'sort_order' => $data['sort_order'] ?? null,
            'is_active' => $data['is_active'] ?? null,
        ], fn ($value) => $value !== null));

        return $technique->fresh();
    }

    /**
     * Удаление вида.
     *
     * Если по виду уже есть заявки — не удаляем, а выключаем: иначе
     * пропали бы подтверждённые достижения игроков.
     */
    public function deleteTechnique(BridgeTechnique $technique): void
    {
        if ($technique->submissions()->exists()) {
            $technique->update(['is_active' => false]);

            return;
        }

        $technique->delete();
    }

    /** Куратор добавляет подвид. */
    public function createVariant(BridgeTechnique $technique, string $label): BridgeTechniqueVariant
    {
        $key = $this->uniqueVariantKey($technique, $label);

        $max = (int) $technique->allVariants()->max('sort_order');

        return $technique->allVariants()->create([
            'key' => $key,
            'label' => $label,
            'sort_order' => $max + 1,
            'is_active' => true,
        ]);
    }

    /** Куратор правит подвид. */
    public function updateVariant(BridgeTechniqueVariant $variant, array $data): BridgeTechniqueVariant
    {
        $variant->update(array_filter([
            'label' => $data['label'] ?? null,
            'sort_order' => $data['sort_order'] ?? null,
            'is_active' => $data['is_active'] ?? null,
            'is_special' => $data['is_special'] ?? null,
        ], fn ($value) => $value !== null));

        return $variant->fresh();
    }

    public function deleteVariant(BridgeTechniqueVariant $variant): void
    {
        $variant->delete();
    }

    /** Ключ вида: латиница из названия, с запасным вариантом. */
    private function uniqueTechniqueKey(string $label): string
    {
        $base = Str::slug($label, '_') ?: 'technique';
        $key = $base;
        $i = 2;

        while (BridgeTechnique::query()->where('key', $key)->exists()) {
            $key = $base . '_' . $i++;
        }

        return $key;
    }

    private function uniqueVariantKey(BridgeTechnique $technique, string $label): string
    {
        $base = Str::slug($label, '_') ?: 'variant';
        $key = $base;
        $i = 2;

        while ($technique->allVariants()->where('key', $key)->exists()) {
            $key = $base . '_' . $i++;
        }

        return $key;
    }

    /* ----------------------------- Топ ----------------------------- */

    /**
     * Место в бридже: по очкам рейтинга (сумма аспектов — то, что видно в
     * топе), при равных очках — у кого больше подтверждённых видов.
     * Раньше было наоборот, и игрок с 169 очками стоял выше игрока с 210
     * только потому, что подтвердил больше видов.
     * Одно число, чтобы работала общая курсорная пагинация.
     */
    public function scoreExpression(): string
    {
        $count = $this->confirmedCountExpression();
        $total = $this->aspectsTotalExpression();

        return '(' . $total . ' * ' . self::TOTAL_WEIGHT . ' + ' . $count . ')';
    }

    public function confirmedCountExpression(): string
    {
        return "COALESCE((
            SELECT COUNT(*) FROM user_bridge_techniques ubt
            WHERE ubt.user_id = users.id AND ubt.status = 'confirmed'
        ), 0)";
    }

    public function aspectsTotalExpression(): string
    {
        return "COALESCE((
            SELECT SUM(COALESCE(ubt.stability, 0) + COALESCE(ubt.speed, 0) + COALESCE(ubt.difficulty, 0))
            FROM user_bridge_techniques ubt
            WHERE ubt.user_id = users.id AND ubt.status = 'confirmed'
        ), 0)";
    }

    /** Сводка игрока для профиля: подтверждённые виды и их сумма. */
    public function summary(User $user): array
    {
        $rows = $this->confirmedForUser($user);

        return [
            'confirmed_count' => $rows->count(),
            'aspects_total' => (int) $rows->sum(fn (UserBridgeTechnique $row) => $row->total),
            'score_total' => (int) $rows->sum(fn (UserBridgeTechnique $row) => (int) $row->score),
        ];
    }

    /** Пересчитывает ничего не хранящегося: топ считается запросом. */
    public function rankOf(User $user): array
    {
        if ($user->isUnranked()) {
            return [null, 0];
        }

        $summary = $this->summary($user);

        if ($summary['confirmed_count'] === 0) {
            return [null, 0];
        }

        $score = $summary['aspects_total'] * self::TOTAL_WEIGHT + $summary['confirmed_count'];

        $ahead = User::query()
            ->inRanking()
            ->whereRaw($this->scoreExpression() . ' > ?', [$score])
            ->count();

        $total = User::query()
            ->inRanking()
            ->whereRaw($this->confirmedCountExpression() . ' > 0')
            ->count();

        return [$ahead + 1, $total];
    }
}
