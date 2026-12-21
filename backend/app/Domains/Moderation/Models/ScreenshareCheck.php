<?php

namespace App\Domains\Moderation\Models;

use App\Domains\Users\Models\User;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;

final class ScreenshareCheck extends Model
{
    protected $guarded = ['id'];

    protected $casts = [
        'suspect_online' => 'boolean', 'frozen' => 'boolean', 'code_received' => 'boolean',
        'expires_at' => 'datetime', 'claimed_at' => 'datetime', 'finished_at' => 'datetime',
        'messages_purged_at' => 'datetime',
    ];

    public function suspect(): BelongsTo
    {
        return $this->belongsTo(User::class, 'suspect_id');
    }

    public function requester(): BelongsTo
    {
        return $this->belongsTo(User::class, 'requested_by_id');
    }

    public function checker(): BelongsTo
    {
        return $this->belongsTo(User::class, 'checker_id');
    }
}
