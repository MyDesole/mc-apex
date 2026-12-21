<?php

namespace App\Domains\Notifications\Listeners;

use App\Domains\Notifications\Events\NotificationCreated;
use App\Domains\Users\Models\User;
use Illuminate\Notifications\DatabaseNotification;
use Illuminate\Notifications\Events\NotificationSent;
use Illuminate\Support\Facades\DB;

final class BroadcastStoredNotification
{
    public function handle(NotificationSent $event): void
    {
        if ($event->channel !== 'database' || ! $event->notifiable instanceof User || ! $event->response instanceof DatabaseNotification) {
            return;
        }

        $userId = (int) $event->notifiable->getKey();
        $notification = $event->response;
        $payload = array_merge($notification->data, [
            'id' => $notification->id,
            'created_at' => $notification->created_at?->toIso8601String(),
        ]);

        DB::afterCommit(fn () => rescue(fn () => NotificationCreated::dispatch($userId, $payload)));
    }
}
