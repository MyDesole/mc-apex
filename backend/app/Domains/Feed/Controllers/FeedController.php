<?php

namespace App\Domains\Feed\Controllers;

use App\Domains\Feed\Events\FeedChanged;
use App\Domains\Feed\Models\FeedComment;
use App\Domains\Feed\Models\FeedLike;
use App\Domains\Feed\Models\FeedPost;
use App\Domains\Feed\Requests\StorePostRequest;
use App\Domains\Feed\Services\FeedActivityService;
use App\Domains\Feed\Services\FeedPreferences;
use App\Domains\Feed\Services\FeedRecommender;
use App\Domains\Feed\Services\FeedService;
use App\Domains\Users\Models\User;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Storage;
use Illuminate\Validation\ValidationException;
use Symfony\Component\HttpFoundation\BinaryFileResponse;

class FeedController extends Controller
{
    public function __construct(private readonly FeedService $feed) {}

    public function index(Request $request): JsonResponse
    {
        $filters = $request->validate([
            'sort' => ['nullable', 'in:new,recommended,friends,following'], 'user_id' => ['nullable', 'integer', 'min:1', 'prohibits:clan_id'],
            'clan_id' => ['nullable', 'integer', 'min:1'], 'before' => ['nullable', 'integer', 'min:1'],
            'snapshot' => ['nullable', 'uuid'], 'page' => ['nullable', 'integer', 'min:1', 'max:100'],
        ]);

        return response()->json($this->feed->page(($request->user() ?? $request->user('sanctum')), $filters));
    }

    public function sync(Request $request): JsonResponse
    {
        $data = $request->validate(['ids' => ['required', 'array', 'max:100'], 'ids.*' => ['integer', 'min:1', 'distinct'], 'sort' => ['nullable', 'in:new,recommended,friends,following'], 'user_id' => ['nullable', 'integer', 'min:1'], 'clan_id' => ['nullable', 'integer', 'min:1']]);
        $viewer = $request->user() ?? $request->user('sanctum');
        $query = $this->feed->query($viewer)->whereIn('id', $data['ids']);
        if (($data['sort'] ?? null) === 'friends') {
            abort_unless($viewer, 401);
            $query->whereNull('clan_id')->whereIn('user_id', app(FeedRecommender::class)->friendIds($viewer));
        }
        if (! empty($data['user_id'])) {
            $query->where('user_id', $data['user_id'])->whereNull('clan_id');
        }
        if (! empty($data['clan_id'])) {
            $query->where('clan_id', $data['clan_id']);
        }
        if (($data['sort'] ?? null) === 'following') {
            abort_unless($viewer, 401);
            app(FeedPreferences::class)->following($query, $viewer);
        }
        if (empty($data['user_id']) && empty($data['clan_id'])) {
            app(FeedPreferences::class)->filter($query, $viewer);
        }
        $posts = $query->get();

        return response()->json(['posts' => $posts->map(fn ($post) => $this->feed->present($post, $viewer))]);
    }

    public function publishers(Request $request): JsonResponse
    {
        return response()->json(['clans' => $this->feed->publishers($request->user())]);
    }

    public function show(Request $request, int $post): JsonResponse
    {
        $viewer = ($request->user() ?? $request->user('sanctum'));

        return response()->json(['post' => $this->feed->present($this->feed->query($viewer)->findOrFail($post), $viewer)]);
    }

    public function store(StorePostRequest $request): JsonResponse
    {
        $post = $this->feed->create($request->user(), $request->validated(), $request->file('attachment'));

        return response()->json(['post' => $this->feed->present($this->feed->query($request->user())->findOrFail($post->id), $request->user())], 201);
    }

    public function update(Request $request, int $post): JsonResponse
    {
        $row = FeedPost::visible()->findOrFail($post);
        abort_unless($this->feed->canEdit($row, $request->user()), 403);
        $data = $request->validate(['body' => ['present', 'nullable', 'string', 'max:5000']]);
        $body = trim($data['body'] ?? '');
        if ($body === '' && ! $row->attachment_path && ! $row->is_repost) {
            throw ValidationException::withMessages(['body' => 'Напиши текст поста.']);
        }
        if ($body !== ($row->body ?? '')) {
            $row->forceFill(['body' => $body ?: null, 'edited_at' => now()])->save();
        }

        return response()->json(['post' => $this->feed->present($this->feed->query($request->user())->findOrFail($post), $request->user())]);
    }

    public function updateComment(Request $request, FeedComment $comment): JsonResponse
    {
        $post = FeedPost::visible()->findOrFail($comment->post_id);
        abort_unless((int) $comment->user_id === (int) $request->user()->id, 403);
        $data = $request->validate(['body' => ['required', 'string', 'max:2000']]);
        $body = trim($data['body']);
        if ($body === '') {
            throw ValidationException::withMessages(['body' => 'Напиши текст комментария.']);
        }
        if ($body !== $comment->body) {
            $comment->forceFill(['body' => $body, 'edited_at' => now()])->save();
        }

        return response()->json(['comment' => $this->comment($comment->load(['author.clanMember.clan', 'replyTo.author'])->loadCount('replies'), $request->user(), $post)]);
    }

    public function destroy(Request $request, FeedPost $post): JsonResponse
    {
        abort_unless($this->feed->canManage($post, $request->user()), 403);
        $post->delete();
        if ($post->attachment_path) {
            Storage::disk('local')->delete($post->attachment_path);
        }

        return response()->json(['ok' => true]);
    }

    public function like(Request $request, int $post): JsonResponse
    {
        $row = FeedPost::visible()->findOrFail($post);
        if ($request->isMethod('DELETE')) {
            $removed = FeedLike::where('post_id', $row->id)->where('user_id', $request->user()->id)->delete();
            if ($removed) {
                FeedChanged::publish((int) $row->id, 'reaction');
            }
        } else {
            DB::transaction(function () use ($row, $request) {
                $created = FeedLike::insertOrIgnore(['post_id' => $row->id, 'user_id' => $request->user()->id, 'created_at' => now()]);
                if ($created) {
                    FeedChanged::publish((int) $row->id, 'reaction');
                    app(FeedActivityService::class)->liked($row, $request->user());
                }
            });
        }

        return response()->json(['liked' => ! $request->isMethod('DELETE'), 'likes_count' => $row->likes()->count()]);
    }

    public function likes(Request $request, int $post): JsonResponse
    {
        $row = FeedPost::visible()->findOrFail($post);
        $request->validate(['page' => ['nullable', 'integer', 'min:1', 'max:100000']]);
        $likes = $row->likes()->with(['user:id,username,avatar,name_effect,name_icon,profile_title', 'user.clanMember.clan:id,tag,banner_color,frozen_at,is_banned'])
            ->orderByDesc('id')->paginate(20);

        return response()->json($likes->through(fn ($like) => $this->feed->author($like->user)));
    }

    public function view(Request $request, int $post): JsonResponse
    {
        $viewer = $request->user() ?? $request->user('sanctum');
        $identity = $viewer ? 'user:'.$viewer->id : 'guest:'.$request->ip().':'.substr($request->userAgent() ?? '', 0, 500);
        $hash = hash_hmac('sha256', $identity, config('app.key'));
        $count = DB::transaction(function () use ($post, $viewer, $hash) {
            $row = FeedPost::visible()->lockForUpdate()->findOrFail($post);
            // Own previews do not count. A unique database key prevents reload inflation.
            if ((int) $row->user_id !== (int) $viewer?->id) {
                $inserted = DB::table('feed_post_views')->insertOrIgnore(['post_id' => $row->id, 'viewer_hash' => $hash, 'created_at' => now()]);
                if ($inserted) {
                    $row->increment('views_count');
                }
            }

            return (int) $row->views_count;
        });

        return response()->json(['views_count' => $count]);
    }

    public function comments(Request $request, int $post): JsonResponse
    {
        $row = FeedPost::visible()->findOrFail($post);
        $viewer = ($request->user() ?? $request->user('sanctum'));

        $data = $request->validate(['parent_id' => ['nullable', 'integer', 'min:1']]);
        $parentId = $data['parent_id'] ?? null;
        if ($parentId) {
            $row->comments()->whereNull('parent_id')->findOrFail($parentId);
        }
        $query = $row->comments()->where('parent_id', $parentId)
            ->with(['author:id,username,avatar,name_effect,name_icon,profile_title', 'author.clanMember.clan:id,tag,banner_color,frozen_at,is_banned', 'replyTo.author:id,username,avatar,name_effect,name_icon,profile_title'])
            ->withCount('replies');
        $parentId ? $query->oldest('id') : $query->latest('id');

        return response()->json($query->paginate(20)
            ->through(fn ($comment) => $this->comment($comment, $viewer, $row)));
    }

    public function storeComment(Request $request, int $post): JsonResponse
    {
        $row = FeedPost::visible()->findOrFail($post);
        $data = $request->validate(['body' => ['required', 'string', 'max:2000'], 'parent_id' => ['nullable', 'integer', 'min:1']]);
        $parent = ! empty($data['parent_id']) ? $row->comments()->findOrFail($data['parent_id']) : null;
        $comment = DB::transaction(function () use ($row, $request, $data, $parent) {
            $comment = $row->comments()->create(['user_id' => $request->user()->id, 'body' => $data['body'], 'parent_id' => $parent ? ($parent->parent_id ?? $parent->id) : null, 'reply_to_comment_id' => $parent?->id]);
            app(FeedActivityService::class)->commented($row, $comment, $parent);

            return $comment;
        });

        return response()->json(['comment' => $this->comment($comment->load(['author.clanMember.clan', 'replyTo.author'])->loadCount('replies'), $request->user(), $row)], 201);
    }

    public function deleteComment(Request $request, FeedComment $comment): JsonResponse
    {
        $post = FeedPost::visible()->findOrFail($comment->post_id);
        abort_unless((int) $comment->user_id === (int) $request->user()->id || $this->feed->canManage($post, $request->user()), 403);
        $deleted = $comment->replies()->count() + 1;
        $comment->delete();

        return response()->json(['ok' => true, 'deleted_count' => $deleted]);
    }

    private function comment(FeedComment $comment, ?User $viewer, FeedPost $post): array
    {
        return ['id' => $comment->id, 'parent_id' => $comment->parent_id, 'replies_count' => (int) $comment->replies_count, 'reply_to' => $comment->replyTo?->author ? ['id' => $comment->replyTo->author->id, 'username' => $comment->replyTo->author->username] : null, 'body' => $comment->body, 'created_at' => $comment->created_at?->toIso8601String(),
            'author' => $this->feed->author($comment->author), 'edited_at' => $comment->edited_at?->toIso8601String(),
            'can_edit' => $viewer && (int) $viewer->id === (int) $comment->user_id,
            'can_delete' => $viewer && ((int) $viewer->id === (int) $comment->user_id || $this->feed->canManage($post, $viewer))];
    }

    public function attachment(int $post): BinaryFileResponse
    {
        $row = FeedPost::visible()->findOrFail($post);
        abort_unless($row->attachment_path && Storage::disk('local')->exists($row->attachment_path), 404);
        $inline = str_starts_with($row->attachment_mime, 'image/') || str_starts_with($row->attachment_mime, 'video/');
        $response = response()->file(Storage::disk('local')->path($row->attachment_path), [
            'Content-Type' => $row->attachment_mime, 'X-Content-Type-Options' => 'nosniff', 'Cache-Control' => 'private, no-store',
        ]);
        $response->setContentDisposition($inline ? 'inline' : 'attachment', $row->attachment_name);

        return $response;
    }
}
