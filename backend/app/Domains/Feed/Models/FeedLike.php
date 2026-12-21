<?php

namespace App\Domains\Feed\Models;

use App\Domains\Feed\Events\FeedChanged;
use App\Domains\Users\Models\User;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class FeedLike extends Model
{
    protected $table = 'feed_post_likes';

    public $timestamps = false;

    public function user(): BelongsTo
    {
        return $this->belongsTo(User::class);
    }

    protected static function booted(): void
    {
        static::created(fn (self $row) => FeedChanged::publish((int) $row->post_id, 'reaction'));
        static::deleted(fn (self $row) => FeedChanged::publish((int) $row->post_id, 'reaction'));
    }

    protected $fillable = ['post_id', 'user_id', 'created_at'];
}
