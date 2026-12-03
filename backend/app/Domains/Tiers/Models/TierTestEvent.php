<?php

namespace App\Domains\Tiers\Models;

use App\Domains\Users\Models\User;
use Illuminate\Database\Eloquent\Model;

final class TierTestEvent extends Model
{
    public const UPDATED_AT = null;

    protected $fillable = ['tier_test_id', 'actor_id', 'actor_name', 'action', 'subject_name'];

    public static function record(TierTest $test, User $actor, string $action, ?string $subjectName = null): void
    {
        self::create([
            'tier_test_id' => $test->id,
            'actor_id' => $actor->id,
            'actor_name' => $actor->username,
            'action' => $action,
            'subject_name' => $subjectName,
        ]);
    }
}
