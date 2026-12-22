<?php

namespace App\Domains\Feed\Models;

use App\Domains\Clan\Models\Clan;
use App\Domains\Feed\Events\FeedChanged;
use App\Domains\Users\Models\User;
use Illuminate\Database\Eloquent\Builder;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;
use Illuminate\Database\Eloquent\Relations\HasMany;
use Illuminate\Database\Eloquent\SoftDeletes;

class FeedPost extends Model
{
    use SoftDeletes;

    protected static function booted(): void
    {
        static::created(fn (self $row) => FeedChanged::publish((int) $row->id, 'created'));
        static::updated(fn (self $row) => FeedChanged::publish((int) $row->id, 'updated'));
        static::deleted(fn (self $row) => FeedChanged::publish((int) $row->id, 'deleted'));
    }

    protected $fillable = ['user_id', 'clan_id', 'body', 'original_post_id', 'is_repost', 'attachment_path', 'attachment_name', 'attachment_mime', 'attachment_size'];

    protected $casts = ['is_repost' => 'boolean', 'edited_at' => 'datetime'];

    public function author(): BelongsTo
    {
        return $this->belongsTo(User::class, 'user_id');
    }

    public function clan(): BelongsTo
    {
        return $this->belongsTo(Clan::class);
    }

    public function original(): BelongsTo
    {
        return $this->belongsTo(self::class, 'original_post_id');
    }

    public function likes(): HasMany
    {
        return $this->hasMany(FeedLike::class, 'post_id');
    }

    public function comments(): HasMany
    {
        return $this->hasMany(FeedComment::class, 'post_id');
    }

    public function reposts(): HasMany
    {
        return $this->hasMany(self::class, 'original_post_id');
    }

    public function scopeVisible(Builder $query): Builder
    {
        return $query->where(fn ($q) => $q->whereNull('clan_id')->orWhereHas('clan', fn ($clan) => $clan->where('is_banned', false)));
    }
}
