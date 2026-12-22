<?php

namespace App\Domains\Feed\Services;

use App\Domains\Clan\Models\ClanMember;
use App\Domains\Feed\Models\FeedPost;
use App\Domains\Users\Models\User;
use App\Domains\Users\Support\StaffAccess;
use Illuminate\Database\Eloquent\Builder;
use Illuminate\Http\UploadedFile;
use Illuminate\Support\Carbon;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Storage;
use Illuminate\Support\Str;
use Illuminate\Validation\ValidationException;
use Throwable;

class FeedService
{
    public const UNVERIFIED_HOURLY_LIMIT = 3;

    public const PAGE_SIZE = 20;

    public const CANDIDATES = 500;

    public const DAILY_CANDIDATES = 100;

    public function publishers(User $user): array
    {
        return ClanMember::with('clan')->where('user_id', $user->id)->get()
            ->filter(fn ($member) => $member->can('news') && $member->clan && ! $member->clan->is_banned && ! $member->clan->frozen_at)
            ->map(fn ($member) => ['id' => $member->clan_id, 'name' => $member->clan->name, 'tag' => $member->clan->tag])->values()->all();
    }

    public function assertPublisher(User $user, ?int $clanId): void
    {
        if (! $clanId) {
            return;
        }
        $member = ClanMember::with('clan')->where('user_id', $user->id)->where('clan_id', $clanId)->first();
        abort_unless($member && $member->can('news') && ! $member->clan->is_banned && ! $member->clan->frozen_at,
            403, 'Писать от имени клана может лидер, офицер или участник с правом «Новости».');
    }

    public function canManage(FeedPost $post, ?User $user): bool
    {
        if (! $user) {
            return false;
        }
        if (! $post->clan_id && (int) $post->user_id === (int) $user->id) {
            return true;
        }
        $key = 'feed.manage.'.$user->id;
        $access = request()->attributes->get($key);
        if ($access === null) {
            $staff = StaffAccess::enabled() ? StaffAccess::allows($user, 'feed') : in_array($user->role, ['admin', 'moderator'], true);
            $clans = $staff ? [] : ClanMember::where('user_id', $user->id)->get()->filter(fn ($member) => $member->can('news'))->pluck('clan_id')->map(fn ($id) => (int) $id)->all();
            $access = ['staff' => $staff, 'clans' => $clans];
            request()->attributes->set($key, $access);
        }

        return $access['staff'] || ($post->clan_id && in_array((int) $post->clan_id, $access['clans'], true));
    }

    public function canEdit(FeedPost $post, ?User $user): bool
    {
        if (! $user || (int) $post->user_id !== (int) $user->id) {
            return false;
        }
        if (! $post->clan_id) {
            return true;
        }
        $key = 'feed.publishers.'.$user->id;
        $ids = request()->attributes->get($key);
        if ($ids === null) {
            $ids = array_column($this->publishers($user), 'id');
            request()->attributes->set($key, $ids);
        }

        return in_array((int) $post->clan_id, array_map('intval', $ids), true);
    }

    public function query(?User $viewer): Builder
    {
        return FeedPost::visible()->with(['author:id,username,avatar,name_effect,name_icon,profile_title', 'author.clanMember.clan:id,tag,banner_color,frozen_at,is_banned', 'clan:id,name,tag,avatar',
            'original' => fn ($q) => $q->visible()->with(['author:id,username,avatar,name_effect,name_icon,profile_title', 'author.clanMember.clan:id,tag,banner_color,frozen_at,is_banned', 'clan:id,name,tag,avatar'])])
            ->withCount(['likes', 'comments', 'reposts'])
            ->withExists(['likes as liked' => fn ($q) => $q->where('user_id', $viewer?->id ?? 0)]);
    }

    public function author(User $user): array
    {
        $clan = $user->clanMember?->clan;
        $visible = $clan && ! $clan->is_banned && ! $clan->frozen_at;

        return ['id' => $user->id, 'username' => $user->username, 'avatar_url' => $user->avatar_url,
            'name_effect' => $user->name_effect, 'name_icon' => $user->name_icon, 'profile_title' => $user->profile_title,
            'clan_tag' => $visible ? $clan->tag : null, 'clan_color' => $visible ? $clan->banner_color : null];
    }

    public function present(FeedPost $post, ?User $viewer, bool $original = false): array
    {
        $clan = $post->clan;
        $data = [
            'edited_at' => $post->edited_at?->toIso8601String(),
            'id' => $post->id, 'body' => $post->body ?? '', 'created_at' => $post->created_at?->toIso8601String(),
            'author' => $this->author($post->author),
            'clan' => $clan ? ['id' => $clan->id, 'name' => $clan->name, 'tag' => $clan->tag, 'avatar_url' => $clan->avatar_url] : null,
            'attachment' => $post->attachment_path ? [
                'url' => '/api/feed/posts/'.$post->id.'/attachment', 'name' => $post->attachment_name,
                'mime' => $post->attachment_mime, 'size' => (int) $post->attachment_size,
                'kind' => str_starts_with($post->attachment_mime, 'image/') ? 'image' : (str_starts_with($post->attachment_mime, 'video/') ? 'video' : 'file'),
            ] : null,
            'is_repost' => (bool) $post->is_repost, 'views_count' => (int) $post->views_count,
        ];
        if (! $original) {
            $data += ['likes_count' => (int) $post->likes_count, 'comments_count' => (int) $post->comments_count,
                'reposts_count' => (int) $post->reposts_count, 'liked' => (bool) $post->liked,
                'can_delete' => $this->canManage($post, $viewer), 'can_edit' => $this->canEdit($post, $viewer),
                'following' => app(FeedPreferences::class)->follows($viewer, $post->clan_id, (int) $post->user_id),
                'original' => $post->original ? $this->present($post->original, $viewer, true) : null];
        }

        return $data;
    }

    public function create(User $user, array $data, ?UploadedFile $file): FeedPost
    {
        $clanId = empty($data['clan_id']) ? null : (int) $data['clan_id'];
        $this->assertPublisher($user, $clanId);
        $path = null;
        if ($file) {
            $path = $file->store('feed', 'local');
            abort_unless($path, 500, 'Не удалось сохранить вложение. Попробуйте ещё раз.');
        }
        try {
            return DB::transaction(function () use ($user, $data, $clanId, $file, $path) {
                // Serialize repost creation for this identity to avoid duplicate shares from two tabs.
                $publisher = User::whereKey($user->id)->lockForUpdate()->firstOrFail();
                // Count all identities and deleted publications; deletion must not reset the quota.
                if (! $publisher->is_verified) {
                    $recent = FeedPost::withTrashed()->where('user_id', $user->id)->where('created_at', '>', now()->subHour());
                    if ($recent->count() >= self::UNVERIFIED_HOURLY_LIMIT) {
                        $oldest = (clone $recent)->oldest('created_at')->value('created_at');
                        $retry = max(1, (int) ceil(now()->diffInSeconds(Carbon::parse($oldest)->addHour(), false)));
                        abort(429, 'Максимум 3 поста за час для неверифицированного аккаунта. Попробуй позже.', ['Retry-After' => (string) $retry]);
                    }
                }
                $this->assertPublisher($user, $clanId);
                $source = null;
                if (! empty($data['original_post_id'])) {
                    $source = FeedPost::visible()->findOrFail($data['original_post_id']);
                    if ($source->is_repost) {
                        $source = FeedPost::visible()->findOrFail($source->original_post_id);
                    }
                    $duplicate = FeedPost::where('original_post_id', $source->id)
                        ->when($clanId, fn ($q) => $q->where('clan_id', $clanId), fn ($q) => $q->whereNull('clan_id')->where('user_id', $user->id))->exists();
                    if ($duplicate) {
                        throw ValidationException::withMessages(['original_post_id' => 'Эта запись уже есть на выбранной странице.']);
                    }
                }

                return FeedPost::create([
                    'user_id' => $user->id, 'clan_id' => $clanId, 'body' => trim($data['body'] ?? '') ?: null,
                    'original_post_id' => $source?->id, 'is_repost' => $source !== null,
                    'attachment_path' => $path, 'attachment_name' => $file ? mb_substr(preg_replace('/[\\x00-\\x1f\\x7f]/u', '', basename(str_replace('\\\\', '/', $file->getClientOriginalName()))) ?: 'attachment', 0, 250) : null,
                    'attachment_mime' => $file?->getMimeType() === 'application/mp4' ? 'video/mp4' : $file?->getMimeType(), 'attachment_size' => $file?->getSize(),
                ]);
            });
        } catch (Throwable $e) {
            if ($path) {
                Storage::disk('local')->delete($path);
            }
            throw $e;
        }
    }

    public function page(?User $user, array $filters): array
    {
        $query = $this->query($user);
        if (! empty($filters['user_id'])) {
            $query->where('user_id', $filters['user_id'])->whereNull('clan_id');
        }
        if (! empty($filters['clan_id'])) {
            $query->where('clan_id', $filters['clan_id']);
        }
        if (($filters['sort'] ?? null) === 'friends') {
            abort_unless($user, 401, 'Войди, чтобы читать посты друзей.');
            $query->whereNull('clan_id')->whereIn('user_id', app(FeedRecommender::class)->friendIds($user));
        }
        if (($filters['sort'] ?? null) === 'following') {
            abort_unless($user, 401);
            app(FeedPreferences::class)->following($query, $user);
        }
        if (empty($filters['user_id']) && empty($filters['clan_id'])) {
            app(FeedPreferences::class)->filter($query, $user);
        }
        $recommended = ($filters['sort'] ?? 'recommended') === 'recommended' && empty($filters['user_id']) && empty($filters['clan_id']);
        if (! $recommended) {
            if (! empty($filters['before'])) {
                $query->where('id', '<', $filters['before']);
            }
            $rows = $query->orderByDesc('id')->limit(self::PAGE_SIZE + 1)->get();
            $more = $rows->count() > self::PAGE_SIZE;
            $rows = $rows->take(self::PAGE_SIZE);

            return ['posts' => $rows->map(fn ($post) => $this->present($post, $user))->values(), 'has_more' => $more,
                'before' => $more ? $rows->last()->id : null];
        }
        $snapshot = $filters['snapshot'] ?? null;
        $page = (int) ($filters['page'] ?? 1);
        if ($snapshot) {
            $saved = Cache::get('feed:'.$snapshot);
            abort_unless($saved && $saved['viewer'] === ($user?->id ?? 0), 422, 'Лента обновилась. Обновите список.');
            $ids = $saved['ids'];
        } else {
            $ids = $this->recommend($user);
            $snapshot = (string) Str::uuid();
            Cache::put('feed:'.$snapshot, ['viewer' => $user?->id ?? 0, 'ids' => $ids], now()->addMinutes(20));
            $page = 1;
        }
        $slice = array_slice($ids, ($page - 1) * self::PAGE_SIZE, self::PAGE_SIZE);
        $rows = app(FeedPreferences::class)->filter($this->query($user), $user)->whereIn('id', $slice)->get()->keyBy('id');

        return ['posts' => collect($slice)->filter(fn ($id) => isset($rows[$id]))->map(fn ($id) => $this->present($rows[$id], $user))->values(),
            'has_more' => count($ids) > $page * self::PAGE_SIZE, 'snapshot' => $snapshot, 'page' => $page];
    }

    private function recommend(?User $user): array
    {
        return app(FeedRecommender::class)->rank($user);
    }
}
