<?php

namespace App\Domains\Feed\Events;

use App\Domains\Feed\Services\FeedRecommender;
use Illuminate\Broadcasting\Channel;
use Illuminate\Contracts\Broadcasting\ShouldBroadcastNow;
use Illuminate\Foundation\Events\Dispatchable;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\DB;

/** Invalidation only: clients fetch public content with their own permissions. */
class FeedChanged implements ShouldBroadcastNow
{
    use Dispatchable;

    public function __construct(public int $postId, public string $kind, public ?int $parentId = null) {}

    public static function publish(int $postId, string $kind, ?int $parentId = null): void
    {
        DB::afterCommit(function () use ($postId, $kind, $parentId) {
            if ($kind !== 'updated') {
                Cache::forget(FeedRecommender::POOL_CACHE);
            }
            rescue(fn () => static::dispatch($postId, $kind, $parentId));
        });
    }

    public function broadcastOn(): array
    {
        return [new Channel('feed')];
    }

    public function broadcastAs(): string
    {
        return 'feed.changed';
    }

    public function broadcastWith(): array
    {
        return ['post_id' => $this->postId, 'kind' => $this->kind, 'parent_id' => $this->parentId];
    }
}
