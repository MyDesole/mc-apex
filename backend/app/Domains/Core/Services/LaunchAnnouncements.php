<?php

namespace App\Domains\Core\Services;

use App\Domains\Games\Winter\WinterLaunchController;
use App\Domains\Users\Models\User;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;

class LaunchAnnouncements
{
    public static function identity(Request $request): string
    {
        // Session ID changes at a real login, not at a page reload. Never store it in plaintext.
        if ($request->hasSession()) {
            return 'session:'.$request->session()->getId();
        }
        $token = $request->user()?->currentAccessToken();

        return 'token:'.($token && method_exists($token, 'getKey') ? $token->getKey() : 'account');
    }

    public function registerLogin(User $user, string $identity): int
    {
        $hash = hash_hmac('sha256', $identity, config('app.key'));

        return DB::transaction(function () use ($user, $hash) {
            DB::table('user_launch_announcements')->insertOrIgnore(['user_id' => $user->id]);
            $state = DB::table('user_launch_announcements')->where('user_id', $user->id)->lockForUpdate()->first();
            $query = DB::table('launch_announcement_logins')->where('user_id', $user->id)->where('login_hash', $hash);
            if ($existing = $query->value('ordinal')) {
                return (int) $existing;
            }
            $ordinal = $state->login_counter + 1;
            DB::table('user_launch_announcements')->where('user_id', $user->id)->update(['login_counter' => $ordinal]);
            DB::table('launch_announcement_logins')->insert(['user_id' => $user->id, 'login_hash' => $hash, 'ordinal' => $ordinal]);

            return $ordinal;
        });
    }

    public function current(User $user, string $identity): ?array
    {
        $ordinal = $this->registerLogin($user, $identity);
        $state = DB::table('user_launch_announcements')->where('user_id', $user->id)->first();
        if (! $state->feed_acknowledged_at) {
            return ['kind' => 'feed', 'id' => 'feed-launch-2026-v1'];
        }
        if ($ordinal <= $state->feed_ack_login_counter || $state->winter_acknowledged_at) {
            return null;
        }
        $winter = WinterLaunchController::announcement();
        if (! $winter || now()->lt($winter['starts_at'])) {
            return null;
        }

        return ['kind' => 'winter', ...$winter];
    }

    public function acknowledge(User $user, string $identity, string $kind): void
    {
        $ordinal = $this->registerLogin($user, $identity);
        DB::transaction(function () use ($user, $ordinal, $kind) {
            $query = DB::table('user_launch_announcements')->where('user_id', $user->id);
            $state = (clone $query)->lockForUpdate()->first();
            if ($kind === 'feed') {
                if (! $state->feed_acknowledged_at) {
                    $query->update(['feed_acknowledged_at' => now(), 'feed_ack_login_counter' => $state->login_counter]);
                }

                return;
            }
            if ($state->winter_acknowledged_at) {
                return;
            }
            abort_unless($state->feed_acknowledged_at && $ordinal > $state->feed_ack_login_counter, 422, 'Анонс ивента появится при следующем входе после знакомства с лентой.');
            $winter = WinterLaunchController::announcement();
            abort_unless($winter && now()->gte($winter['starts_at']), 422, 'Анонс ивента сейчас недоступен.');
            $query->update(['winter_acknowledged_at' => now()]);
            // Keep the older explicit receipt in sync for clients already open before this update.
            DB::table('winter_launch_impressions')->insertOrIgnore(['user_id' => $user->id, 'campaign' => $winter['id'], 'shown_at' => now()]);
            DB::table('winter_launch_impressions')->where('user_id', $user->id)->where('campaign', $winter['id'])->update(['dismissed_at' => now()]);
        });
    }
}
