<?php

namespace App\Domains\Discord\Services;

use App\Domains\Support\Models\SupportMessage;
use App\Domains\Support\Models\SupportTicket;
use App\Domains\Support\Services\SupportAttachments;
use App\Domains\Users\Models\User;

final class DiscordTickets
{
    public function __construct(private readonly DiscordProfile $profiles) {}

    public function ticket(SupportTicket $ticket): array
    {
        $ticket->loadMissing('user', 'assignee');

        return [
            'id' => $ticket->id,
            'status' => $ticket->status === SupportTicket::STATUS_CLOSED
                ? 'closed'
                : ($ticket->assigned_to === null ? 'open' : 'claimed'),
            'category' => ['key' => $ticket->category, 'label' => SupportTicket::CATEGORIES[$ticket->category] ?? SupportTicket::CATEGORIES['other']],
            'subject' => $ticket->subject,
            'rating' => $ticket->rating,
            'source' => $ticket->source,
            'url' => $this->profiles->siteUrl('/support/'.$ticket->id),
            'created_at' => $ticket->created_at->toIso8601ZuluString(),
            'updated_at' => $ticket->updated_at->toIso8601ZuluString(),
            'author' => $this->party($ticket->user),
            'assignee' => $this->party($ticket->assignee),
        ];
    }

    public function message(SupportMessage $message): array
    {
        $message->loadMissing('user');
        $data = [
            'id' => $message->id,
            'ticket_id' => $message->ticket_id,
            'source' => $message->source,
            'text' => $message->body,
            'attachments' => SupportAttachments::links($message),
            'created_at' => $message->created_at->toIso8601ZuluString(),
            'author' => $this->identity($message->user) + ['is_staff' => $message->is_staff],
        ];

        if ($message->discord_message_id !== null) {
            $data['discord_message_id'] = $message->discord_message_id;
        }

        return $data;
    }

    public function identity(?User $user): array
    {
        return ['user_id' => $user?->id, 'username' => $user?->username, 'discord_id' => $user?->discord_id];
    }

    private function party(?User $user): ?array
    {
        return $user ? $this->identity($user) + [
            'profile_url' => $this->profiles->siteUrl('/players/'.rawurlencode($user->username)),
        ] : null;
    }
}
