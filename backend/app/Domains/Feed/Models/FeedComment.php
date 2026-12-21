<?php

namespace App\Domains\Feed\Models;

use App\Domains\Feed\Events\FeedChanged;
use App\Domains\Users\Models\User;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;
use Illuminate\Database\Eloquent\Relations\HasMany;

class FeedComment extends Model
{
    protected static function booted(): void
    {
        static::created(fn (self $row) => FeedChanged::publish((int) $row->post_id, 'comment', $row->parent_id));
        static::updated(fn (self $row) => FeedChanged::publish((int) $row->post_id, 'comment', $row->parent_id));
        static::deleted(fn (self $row) => FeedChanged::publish((int) $row->post_id, 'comment', $row->parent_id));
    }

    protected $fillable = ['post_id', 'user_id', 'body', 'parent_id', 'reply_to_comment_id'];

    protected $casts = ['edited_at' => 'datetime'];

    public function replies(): HasMany
    {
        return $this->hasMany(self::class, 'parent_id');
    }

    public function replyTo(): BelongsTo
    {
        return $this->belongsTo(self::class, 'reply_to_comment_id');
    }

    public function author(): BelongsTo
    {
        return $this->belongsTo(User::class, 'user_id');
    }
}
