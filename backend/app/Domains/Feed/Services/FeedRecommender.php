<?php

namespace App\Domains\Feed\Services;

use App\Domains\Clan\Models\ClanMember;
use App\Domains\Feed\Models\FeedPost;
use App\Domains\Friends\Models\Friendship;
use App\Domains\Users\Models\User;
use Illuminate\Support\Carbon;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\DB;

/** Bounded, explainable ranking; never reads message text or private profile data. */
class FeedRecommender
{
    public const POOL_CACHE = 'feed:candidates:v2';

    public const POOL_SECONDS = 15;

    public const SOCIAL_CANDIDATES = 100;

    public const TREND_SLOTS = 3;

    public const PUBLISHER_WINDOW = 5;

    public function friendIds(User $user): array
    {
        return Friendship::where('status', 'accepted')->where(fn ($query) => $query->where('user_id', $user->id)->orWhere('friend_id', $user->id))
            ->get(['user_id', 'friend_id'])->map(fn ($friend) => (int) ($friend->user_id === $user->id ? $friend->friend_id : $friend->user_id))->unique()->values()->all();
    }

    private function candidates($ids): array
    {
        return FeedPost::visible()->whereIn('id', $ids)
            ->select(['id', 'user_id', 'clan_id', 'original_post_id', 'is_repost', 'created_at'])
            ->withCount(['likes', 'comments', 'reposts', 'likes as daily_likes_count' => fn ($q) => $q->where('created_at', '>=', now()->subDay())])
            ->get()->map(fn ($post) => $post->getAttributes())->all();
    }

    public function rank(?User $viewer): array
    {
        $preferences = app(FeedPreferences::class);
        $followUsers = $viewer ? $preferences->ids($viewer, 'follow_user')->pluck('target_id')->all() : [];
        $followClans = $viewer ? $preferences->ids($viewer, 'follow_clan')->pluck('target_id')->all() : [];
        $friends = $viewer ? $this->friendIds($viewer) : [];
        $clan = $viewer ? ClanMember::where('user_id', $viewer->id)->value('clan_id') : null;
        $pool = Cache::remember(self::POOL_CACHE, self::POOL_SECONDS, function () {
            $recent = FeedPost::visible()->latest('id')->limit(FeedService::CANDIDATES)->pluck('id');
            $daily = fn ($q) => $q->where('created_at', '>=', now()->subDay());
            $popular = FeedPost::visible()->whereHas('likes', $daily)->withCount(['likes as daily_likes_count' => $daily])
                ->orderByDesc('daily_likes_count')->orderByDesc('id')->limit(FeedService::DAILY_CANDIDATES)->pluck('id');

            return $this->candidates($recent->merge($popular)->unique());
        });
        // A busy global feed must not push all friend/clan publications out of the candidate window.
        if ($friends || $clan || $followUsers || $followClans) {
            $social = FeedPost::visible()->where(fn ($q) => $q->whereIn('user_id', array_merge($friends, $followUsers))->orWhereIn('clan_id', $followClans)->when($clan, fn ($q) => $q->orWhere('clan_id', $clan)))
                ->latest('id')->limit(self::SOCIAL_CANDIDATES)->pluck('id');
            $pool = collect($pool)->keyBy('id')->union(collect($this->candidates($social))->keyBy('id'))->values()->all();
        }
        if ($viewer && $pool) {
            $allowed = $preferences->filter(FeedPost::visible(), $viewer)->whereIn('id', array_column($pool, 'id'))->pluck('id')->flip();
            $pool = array_values(array_filter($pool, fn ($post) => isset($allowed[$post['id']])));
        }
        if (! $pool) {
            return [];
        }
        $ids = array_column($pool, 'id');
        $affinity = [];
        $seen = [];
        $liked = [];
        if ($viewer) {
            // Repeated comments on one post are one signal; volume cannot buy unlimited affinity.
            foreach (['feed_post_likes' => 1.0, 'feed_comments' => 1.5] as $table => $weight) {
                $signals = DB::table($table.' as activity')->join('feed_posts as post', 'post.id', '=', 'activity.post_id')
                    ->where('activity.user_id', $viewer->id)->where('activity.created_at', '>=', now()->subDays(30))->whereNull('post.deleted_at')
                    ->groupBy('post.user_id', 'post.clan_id')->selectRaw('post.user_id, post.clan_id, COUNT(DISTINCT activity.post_id) as interactions')->get();
                foreach ($signals as $signal) {
                    $key = $signal->clan_id ? 'clan:'.$signal->clan_id : 'user:'.$signal->user_id;
                    $affinity[$key] = ($affinity[$key] ?? 0) + min(5, $signal->interactions) * $weight;
                }
            }
            $hash = hash_hmac('sha256', 'user:'.$viewer->id, config('app.key'));
            $seen = array_fill_keys(DB::table('feed_post_views')->where('viewer_hash', $hash)->whereIn('post_id', $ids)->pluck('post_id')->all(), true);
            $liked = array_fill_keys(DB::table('feed_post_likes')->where('user_id', $viewer->id)->whereIn('post_id', $ids)->pluck('post_id')->all(), true);
        }
        $friendSet = array_fill_keys($friends, true);
        $rankTime = now();
        foreach ($pool as &$post) {
            $post['publisher'] = $post['clan_id'] ? 'clan:'.$post['clan_id'] : 'user:'.$post['user_id'];
            $post['source'] = $post['original_post_id'] ?: $post['id'];
            $age = max(0, $rankTime->diffInHours(Carbon::parse($post['created_at']), false) * -1);
            $fresh = 10 / (1 + $age / 18);
            $engagement = min(8, log(1 + $post['likes_count'] + 2 * $post['comments_count'] + 3 * $post['reposts_count']) * 1.6);
            $daily = min(12, log(1 + $post['daily_likes_count']) * 4);
            $interest = min(6, log(1 + ($affinity[$post['publisher']] ?? 0)) * 2.5);
            $social = (isset($friendSet[$post['user_id']]) ? 4 : 0) + ($clan && (int) $post['clan_id'] === (int) $clan ? 4 : 0);
            $post['seen'] = isset($seen[$post['id']]);
            $following = $post['clan_id'] ? in_array($post['clan_id'], $followClans) : in_array($post['user_id'], $followUsers);
            $post['rank'] = ($fresh + $engagement + $daily + $interest + $social + ($following ? 5 : 0)) * ($post['seen'] ? .4 : 1)
                - (isset($liked[$post['id']]) ? 2 : 0) - ($viewer && $post['user_id'] === $viewer->id ? 3 : 0);
        }
        unset($post);
        $ranked = collect($pool)->sort(fn ($a, $b) => ($b['rank'] <=> $a['rank']) ?: ($b['id'] <=> $a['id']))->values()->all();
        $trending = collect($pool)->filter(fn ($post) => $post['daily_likes_count'] > 0)
            ->sort(fn ($a, $b) => ($b['daily_likes_count'] <=> $a['daily_likes_count']) ?: ($b['rank'] <=> $a['rank']) ?: ($b['id'] <=> $a['id']));
        $result = [];
        $used = [];
        $publishers = [];
        $sources = [];
        // Preserve daily leaders at the top, with one entry per publisher/source.
        foreach ($trending as $post) {
            if (count($result) >= self::TREND_SLOTS) {
                break;
            }
            if (in_array($post['publisher'], $publishers, true) || isset($sources[$post['source']])) {
                continue;
            }
            $result[] = $post['id'];
            $used[$post['id']] = true;
            $publishers[] = $post['publisher'];
            $sources[$post['source']] = true;
        }
        while ($ranked) {
            $index = null;
            foreach ($ranked as $i => $post) {
                if (isset($used[$post['id']])) {
                    unset($ranked[$i]);

                    continue;
                }
                $window = array_slice($publishers, -self::PUBLISHER_WINDOW);
                if (count(array_keys($window, $post['publisher'], true)) < 2 && ! isset($sources[$post['source']])) {
                    $index = $i;
                    break;
                }
            }
            if ($index === null) {
                // Prefer a new source; relax diversity for small feeds rather than dropping posts.
                foreach ($ranked as $i => $post) {
                    if (! isset($used[$post['id']]) && ! isset($sources[$post['source']])) {
                        $index = $i;
                        break;
                    }
                }
            }
            if ($index === null) {
                foreach ($ranked as $i => $post) {
                    if (! isset($used[$post['id']])) {
                        $index = $i;
                        break;
                    }
                }
            }
            if ($index === null) {
                break;
            }
            $post = $ranked[$index];
            unset($ranked[$index]);
            $result[] = $post['id'];
            $used[$post['id']] = true;
            $publishers[] = $post['publisher'];
            $sources[$post['source']] = true;
        }

        return $result;
    }
}
