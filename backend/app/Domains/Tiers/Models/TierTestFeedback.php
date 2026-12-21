<?php

namespace App\Domains\Tiers\Models;

use App\Domains\Users\Models\User;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

class TierTestFeedback extends Model
{
    protected $table = 'tier_test_feedback';

    protected $fillable = ['tier_test_id', 'user_id', 'tester_id', 'rating', 'comment'];

    protected $casts = ['rating' => 'integer'];

    public function tierTest(): BelongsTo
    {
        return $this->belongsTo(TierTest::class);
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
