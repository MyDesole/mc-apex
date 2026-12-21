<?php

namespace App\Domains\Moderation\Models;

use App\Domains\Users\Models\User;
use Illuminate\Database\Eloquent\Attributes\Scope;
use Illuminate\Database\Eloquent\Builder;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

final class Punishment extends Model
{
    public const TYPES = ['ban', 'mute', 'kick', 'rankban', 'ticketban'];

    public const UPDATED_AT = null;

    protected $fillable = [
        'target_id', 'issued_by_id', 'issued_by_console', 'lifted_by_id', 'lifted_by_console', 'type',
        'status', 'source', 'reason', 'evidence_url', 'group_id', 'expires_at', 'lifted_at', 'lift_reason',
    ];

    protected $casts = [
        'expires_at' => 'datetime',
        'lifted_at' => 'datetime',
        'issued_by_console' => 'boolean',
        'lifted_by_console' => 'boolean',
    ];

    #[Scope]
    protected function active(Builder $query): void
    {
        $query->where('status', 'active')->where(fn (Builder $term) => $term
            ->whereNull('expires_at')->orWhere('expires_at', '>', now()));
    }

    public function target(): BelongsTo
    {
        return $this->belongsTo(User::class, 'target_id');
    }

    public function issuer(): BelongsTo
    {
        return $this->belongsTo(User::class, 'issued_by_id');
    }

    public function lifter(): BelongsTo
    {
        return $this->belongsTo(User::class, 'lifted_by_id');
    }
}
