<?php

namespace App\Domains\Tiers\Notifications;

use App\Domains\Testers\Models\TesterSlot;
use App\Domains\Tiers\Models\TierTest;
use Illuminate\Bus\Queueable;
use Illuminate\Notifications\Notification;

class TierTestRequestNotification extends Notification
{
    use Queueable;

    public function __construct(
        public TierTest $tierTest,
        public ?TesterSlot $slot = null,
    ) {}

    public function via(object $notifiable): array
    {
        return ['database'];
    }

    public function toArray(object $notifiable): array
    {
        $this->tierTest->loadMissing('user:id,username');

        $mode = $this->tierTest->mode === 'bedwars' ? 'BedWars' : 'PvP';
        $username = $this->tierTest->user->username;
        $message = "{$username} подал заявку на тир-тест ({$mode})";
        if ($this->slot !== null) {
            $time = $this->slot->starts_at->copy()->timezone('Europe/Moscow')->format('d.m в H:i');
            $message = "{$username} записался именно к вам на тир-тест ({$mode}) — {$time} МСК";
        }

        return [
            'type' => 'tier_test_request',
            'tier_test_id' => $this->tierTest->id,
            'user_id' => $this->tierTest->user_id,
            'username' => $this->tierTest->user->username,
            'mode' => $this->tierTest->mode,
            'slot_id' => $this->slot?->id,
            'tester_id' => $this->slot?->user_id,
            'scheduled_at' => $this->slot?->starts_at->toIso8601String(),
            'title' => $this->slot ? 'Запись на ваше время' : 'Новая заявка на тир-тест',
            'body' => $message,
            'message' => $message,
            'url' => $this->slot ? '/tester-dashboard' : '/tester',
        ];
    }
}
