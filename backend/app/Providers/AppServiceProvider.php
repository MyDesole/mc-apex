<?php

namespace App\Providers;

use App\Domains\Achievements\Models\Achievement;
use App\Domains\Achievements\Models\UserAchievement;
use App\Domains\Achievements\Services\AchievementRules;
use App\Domains\Achievements\Services\AchievementService;
use App\Domains\Activity\Observers\ActivityObserver;
use App\Domains\Bridge\Models\UserBridgeTechnique;
use App\Domains\Chat\Models\Conversation;
use App\Domains\Chat\Models\Message;
use App\Domains\Clan\Models\Clan;
use App\Domains\Clan\Models\ClanApplication;
use App\Domains\Clan\Models\ClanEvent;
use App\Domains\Clan\Models\ClanMember;
use App\Domains\Clan\Models\ClanResource;
use App\Domains\Clan\Models\ClanWar;
use App\Domains\Clan\Models\ClanWarParticipant;
use App\Domains\Discord\Observers\DiscordObserver;
use App\Domains\Forum\Models\ForumAttachment;
use App\Domains\Forum\Models\ForumCategory;
use App\Domains\Forum\Models\ForumReply;
use App\Domains\Forum\Models\ForumTopic;
use App\Domains\Friends\Models\Friendship;
use App\Domains\News\Models\News;
use App\Domains\Notifications\Listeners\BroadcastStoredNotification;
use App\Domains\Players\Models\PlayerAspectBedwars;
use App\Domains\Players\Models\PlayerAspectPvp;
use App\Domains\Players\Models\ProfileRecommendation;
use App\Domains\Players\Services\RatingService;
use App\Domains\Shop\Models\ShopItem;
use App\Domains\Shop\Models\ShopSetting;
use App\Domains\Shop\Models\UserInventory;
use App\Domains\Tiers\Models\TierTest;
use App\Domains\Tournaments\Models\Tournament;
use App\Domains\Tournaments\Models\TournamentMatch;
use App\Domains\Tournaments\Models\TournamentParticipant;
use App\Domains\Tournaments\Models\TournamentWin;
use App\Domains\Users\Models\User;
use App\Domains\Wallet\Models\CoinTransaction;
use Illuminate\Cache\RateLimiting\Limit;
use Illuminate\Database\Eloquent\Relations\Relation;
use Illuminate\Notifications\Events\NotificationSent;
use Illuminate\Support\Facades\Event;
use Illuminate\Support\Facades\RateLimiter;
use Illuminate\Support\ServiceProvider;

class AppServiceProvider extends ServiceProvider
{
    /**
     * Register any application services.
     */
    public function register(): void
    {
        //
    }

    /**
     * Bootstrap any application services.
     */
    public function boot(): void
    {
        $discord = $this->app->make(DiscordObserver::class);
        User::updated($discord->userUpdated(...));
        User::deleted($discord->userDeleted(...));
        foreach ([PlayerAspectPvp::class, PlayerAspectBedwars::class] as $aspect) {
            $aspect::created($discord->aspectChanged(...));
            $aspect::updated(function (PlayerAspectPvp|PlayerAspectBedwars $row) use ($discord): void {
                if (array_diff_key($row->getChanges(), ['updated_at' => true])) {
                    $discord->aspectChanged($row);
                }
            });
            $aspect::deleted($discord->aspectChanged(...));
        }
        ClanMember::created($discord->membershipChanged(...));
        ClanMember::updated(function (ClanMember $member) use ($discord): void {
            if ($member->wasChanged(['clan_id', 'role'])) {
                $discord->membershipChanged($member);
            }
        });
        ClanMember::deleted($discord->membershipChanged(...));
        Clan::updated($discord->clanUpdated(...));
        Clan::deleting($discord->clanDeleting(...));
        Clan::deleted($discord->clanDeleted(...));
        RateLimiter::for('discord-bot', fn () => Limit::perSecond(20)->by('discord-bot'));

        /*
         * Короткие имена для полиморфных связей.
         *
         * Поля вроде coin_transactions.reference_type раньше хранили полное
         * имя класса (App\Domains\Shop\Models\ShopItem). Теперь модели живут в доменах,
         * и такие строки пришлось бы переписывать при каждом переносе.
         * Псевдонимы отвязывают данные от пространства имён.
         *
         * Без enforceMorphMap: модели вне списка продолжают работать.
         */
        Relation::morphMap([
            'user' => User::class,
            'clan' => Clan::class,
            'clan_application' => ClanApplication::class,
            'clan_event' => ClanEvent::class,
            'clan_resource' => ClanResource::class,
            'clan_war' => ClanWar::class,
            'forum_topic' => ForumTopic::class,
            'forum_reply' => ForumReply::class,
            'forum_category' => ForumCategory::class,
            'forum_attachment' => ForumAttachment::class,
            'message' => Message::class,
            'conversation' => Conversation::class,
            'shop_item' => ShopItem::class,
            'shop_setting' => ShopSetting::class,
            'user_inventory' => UserInventory::class,
            'achievement' => Achievement::class,
            'user_achievement' => UserAchievement::class,
            'tier_test' => TierTest::class,
            'tournament' => Tournament::class,
            'tournament_match' => TournamentMatch::class,
            'tournament_participant' => TournamentParticipant::class,
            'news' => News::class,
            'friendship' => Friendship::class,
            'coin_transaction' => CoinTransaction::class,
        ]);

        Event::listen(NotificationSent::class, BroadcastStoredNotification::class);

        $this->registerActivityFeed();
        $this->registerAchievementTriggers();
        $this->registerRatingTriggers();
    }

    /**
     * Очки рейтинга хранятся в users.rating_points: пересчитываем игроков,
     * чьи тиры, турниры или войны изменились, — и силу их кланов.
     */
    private function registerRatingTriggers(): void
    {
        $rating = fn () => app(RatingService::class);
        $recalc = fn (...$ids) => $rating()->recalculate($ids);

        foreach ([PlayerAspectPvp::class, PlayerAspectBedwars::class, UserBridgeTechnique::class] as $model) {
            $model::saved(fn ($row) => $recalc($row->user_id));
            $model::deleted(fn ($row) => $recalc($row->user_id));
        }

        // Матч: очки у победителя, прежнего победителя (если исправили) и финалиста
        TournamentMatch::saved(function (TournamentMatch $match) use ($recalc) {
            if (! $match->wasChanged(['winner_id', 'next_match_id']) && ! $match->wasRecentlyCreated) {
                return;
            }
            $participantIds = array_filter([$match->winner_id, $match->getOriginal('winner_id')]);
            $recalc(...TournamentParticipant::whereIn('id', $participantIds)->pluck('user_id')->all());
        });

        // Сменили очки за победу в турнире — пересчитать его участников
        Tournament::updated(function (Tournament $tournament) use ($recalc) {
            if ($tournament->wasChanged('win_points')) {
                $recalc(...$tournament->participants()->pluck('user_id')->all());
            }
        });

        ClanWarParticipant::created(fn (ClanWarParticipant $p) => $recalc($p->user_id));
        ClanWarParticipant::deleted(fn (ClanWarParticipant $p) => $recalc($p->user_id));

        ClanWar::updated(function (ClanWar $war) use ($recalc) {
            if ($war->wasChanged(['status', 'winner_clan_id'])) {
                $recalc(...$war->participants()->pluck('user_id')->all());
            }
        });

        // Вступил или ушёл из клана — меняется сила клана
        ClanMember::created(fn (ClanMember $m) => $rating()->recalculateClans([$m->clan_id]));
        ClanMember::deleted(fn (ClanMember $m) => $rating()->recalculateClans([$m->clan_id]));

        // Игрок стал персоналом или вернулся в игроки — сила клана меняется
        User::updated(function (User $user) use ($rating) {
            if ($user->wasChanged('role')) {
                $rating()->recalculateClans(ClanMember::where('user_id', $user->id)->pluck('clan_id'));
            }
        });
    }

    /**
     * Ачивки, условия которых меняются вне сервисов с явной проверкой:
     * форум, чат, магазин, турниры, рекомендации, рефералы, бридж.
     *
     * Каждое событие проверяет только свою группу условий — сообщение
     * в чате не должно пересчитывать клан и рейтинг.
     */
    private function registerAchievementTriggers(): void
    {
        $check = function (?int $userId, array $groups): void {
            $user = $userId ? User::find($userId) : null;

            if ($user) {
                AchievementService::check($user, $groups);
            }
        };

        foreach ([ForumTopic::class, ForumReply::class] as $model) {
            $model::created(fn ($post) => $check($post->author_id, ['forum']));
            $model::updated(function ($post) use ($check) {
                if ($post->wasChanged('likes_count') && $post->likes_count > $post->getOriginal('likes_count')) {
                    $check($post->author_id, ['forum']);
                }
            });
        }

        ClanMember::created(function (ClanMember $member) use ($check) {
            $clan = $member->clan;
            if ($clan && $clan->members()->count() === AchievementRules::CLAN_SQUAD_SIZE) {
                AchievementService::checkClan($clan->id);
            } else {
                $check($member->user_id, ['clan']);
            }
        });
        ClanMember::updated(function (ClanMember $member) use ($check) {
            if ($member->wasChanged('role')) {
                $check($member->user_id, ['clan']);
            }
        });
        ClanWar::updated(function (ClanWar $war) {
            if ($war->wasChanged('winner_clan_id') && $war->winner_clan_id) {
                AchievementService::checkClan($war->winner_clan_id);
            }
        });

        Message::created(fn (Message $message) => $check($message->user_id, ['chat']));

        UserInventory::created(function (UserInventory $item) use ($check) {
            $check($item->user_id, ['shop']);
            $check($item->gifted_by, ['shop']);
        });

        TournamentParticipant::created(fn (TournamentParticipant $p) => $check($p->user_id, ['tournaments']));
        TournamentWin::created(fn (TournamentWin $win) => $check($win->user_id, ['tournaments']));
        ProfileRecommendation::created(fn (ProfileRecommendation $r) => $check($r->target_id, ['social']));

        UserBridgeTechnique::created(function (UserBridgeTechnique $technique) use ($check) {
            if ($technique->status === UserBridgeTechnique::STATUS_CONFIRMED) {
                $check($technique->user_id, ['bridge']);
            }
        });
        UserBridgeTechnique::updated(function (UserBridgeTechnique $technique) use ($check) {
            if ($technique->wasChanged('status')) {
                $check($technique->user_id, ['bridge']);
            }
        });

        User::created(fn (User $user) => $check($user->referred_by, ['social']));

        User::updated(function (User $user) {
            $groups = array_keys(array_filter([
                'minecraft' => $user->wasChanged('minecraft_linked_at'),
                'bridge' => $user->wasChanged('bridge_rank_id'),
                'shop' => $user->wasChanged('apex_coins_spent'),
            ]));

            if ($groups) {
                AchievementService::check($user, $groups);
            }
        });
    }

    /**
     * Лента «Сейчас на APEX» слушает модели других доменов.
     *
     * Подписка собрана здесь, чтобы модели не знали о ленте: удалить
     * ленту — значит удалить этот метод, а не править пять моделей.
     */
    private function registerActivityFeed(): void
    {
        $observer = fn () => $this->app->make(ActivityObserver::class);

        TierTest::created(fn (TierTest $test) => $observer()->tierTestCreated($test));
        TierTest::updated(fn (TierTest $test) => $observer()->tierTestUpdated($test));
        Clan::created(fn (Clan $clan) => $observer()->clanCreated($clan));
        ClanWar::updated(fn (ClanWar $war) => $observer()->clanWarUpdated($war));
        TournamentWin::created(fn (TournamentWin $win) => $observer()->tournamentWinCreated($win));
        User::updated(fn (User $user) => $observer()->userUpdated($user));
    }
}
