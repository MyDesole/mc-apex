<?php

namespace App\Domains\Tiers\Models;

use App\Domains\Users\Models\User;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;
use Illuminate\Database\Eloquent\Relations\HasOne;

class TierTest extends Model
{
    protected $fillable = [
        'user_id', 'tester_id', 'claimed_by', 'claimed_at',
        'contact_type', 'contact_value', 'preferred_time', 'servers',
        'mode', 'expected_tier', 'status', 'scheduled_at', 'completed_at',
        'result_tier', 'result_score', 'aspects', 'notes',
        'is_priority', 'priority_purchased_at', 'priority_price_paid', 'priority_weight',
        'block_placing', 'rotka', 'movement', 'building', 'ppl', 'bed_play',   // ← добавили
    ];

    protected $casts = [
        'feedback_available_at' => 'datetime',
        'feedback_dismissed_at' => 'datetime',
        'scheduled_at' => 'datetime',
        'completed_at' => 'datetime',
        'claimed_at' => 'datetime',
        'aspects' => 'array',
        'servers' => 'array',
        'is_priority' => 'boolean',
        'priority_purchased_at' => 'datetime',
        'priority_price_paid' => 'integer',
        'priority_weight' => 'integer',
        'result_score' => 'decimal:2',
    ];

    protected static function booted(): void
    {
        static::saving(function (TierTest $test) {
            if ($test->isDirty('status') && $test->status === 'completed'
                && ! $test->feedback_available_at && $test->tester_id
                && (int) $test->tester_id !== (int) $test->user_id) {
                $test->feedback_available_at = now();
            }
        });
    }

    public function feedback(): HasOne
    {
        return $this->hasOne(TierTestFeedback::class);
    }

    public function claimer(): BelongsTo
    {
        return $this->belongsTo(User::class, 'claimed_by');
    }

    public function user(): BelongsTo
    {
        return $this->belongsTo(User::class);
    }

    public function tester(): BelongsTo
    {
        return $this->belongsTo(User::class, 'tester_id');
    }
}
