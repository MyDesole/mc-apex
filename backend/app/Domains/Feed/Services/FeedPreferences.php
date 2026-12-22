<?php

namespace App\Domains\Feed\Services;

use App\Domains\Users\Models\User;
use Illuminate\Database\Eloquent\Builder;
use Illuminate\Support\Facades\DB;

class FeedPreferences
{
    public const KINDS = ['follow_user', 'follow_clan', 'hide_user', 'hide_clan', 'hide_post'];

    public function ids(User $user, string $kind)
    {
        return DB::table('feed_preferences')->select('target_id')->where('user_id', $user->id)->where('kind', $kind);
    }

    public function following(Builder $query, User $user): Builder
    {
        return $query->where(fn ($q) => $q->where(fn ($q) => $q->whereNull('clan_id')->whereIn('user_id', $this->ids($user, 'follow_user')))
            ->orWhereIn('clan_id', $this->ids($user, 'follow_clan')));
    }

    public function filter(Builder $query, ?User $user): Builder
    {
        if (! $user) {
            return $query;
        }
        $visible = function ($q) use ($user) {
            $q->whereNotIn('id', $this->ids($user, 'hide_post'))
                ->where(fn ($q) => $q->whereNull('clan_id')->whereNotIn('user_id', $this->ids($user, 'hide_user'))
                    ->orWhere(fn ($q) => $q->whereNotNull('clan_id')->whereNotIn('clan_id', $this->ids($user, 'hide_clan'))));
        };
        $visible($query);

        // Do not reintroduce a hidden publication or publisher through someone else's repost.
        return $query->whereDoesntHave('original', fn ($q) => $q->where(fn ($q) => $q
            ->whereIn('id', $this->ids($user, 'hide_post'))
            ->orWhere(fn ($q) => $q->whereNull('clan_id')->whereIn('user_id', $this->ids($user, 'hide_user')))
            ->orWhereIn('clan_id', $this->ids($user, 'hide_clan'))));
    }

    public function follows(?User $viewer, ?int $clan, int $author): bool
    {
        if (! $viewer) {
            return false;
        }
        $key = 'feed.preferences.'.$viewer->id;
        $rows = request()->attributes->get($key);
        if ($rows === null) {
            $rows = DB::table('feed_preferences')->where('user_id', $viewer->id)->whereIn('kind', ['follow_user', 'follow_clan'])->get()
                ->mapWithKeys(fn ($row) => [$row->kind.':'.$row->target_id => true])->all();
            request()->attributes->set($key, $rows);
        }

        return isset($rows[($clan ? 'follow_clan:'.$clan : 'follow_user:'.$author)]);
    }
}
