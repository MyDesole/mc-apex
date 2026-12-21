<?php

namespace App\Domains\Feed\Services;

use App\Domains\Feed\Models\FeedComment;
use App\Domains\Feed\Models\FeedPost;
use App\Domains\Feed\Notifications\FeedActivityNotification;
use App\Domains\Users\Models\User;
use Illuminate\Support\Str;

class FeedActivityService
{
    public function liked(FeedPost $post, User $actor): void
    {
        if ((int) $post->user_id === (int) $actor->id) {
            return;
        }
        $recipient = $post->author;
        // Unlike/like loops must not fill someone's notification inbox.
        if ($recipient->notifications()->where('type', FeedActivityNotification::class)
            ->where('data->type', 'feed_like')->where('data->post_id', $post->id)
            ->where('data->actor_id', $actor->id)->where('created_at', '>=', now()->subDay())->exists()) {
            return;
        }
        $this->send($recipient, [
            'type' => 'feed_like', 'actor_id' => $actor->id, 'post_id' => $post->id,
            'title' => 'Новый лайк', 'message' => 'Игроку '.$actor->username.' понравилась твоя запись.',
            'url' => '/feed/posts/'.$post->id,
        ]);
    }

    public function commented(FeedPost $post, FeedComment $comment, ?FeedComment $parent): void
    {
        $actor = $comment->author;
        $recipients = [(int) $post->user_id => 'feed_comment'];
        if ($parent) {
            $recipients[(int) $parent->user_id] = 'feed_reply';
        }
        unset($recipients[(int) $actor->id]);
        foreach ($recipients as $id => $type) {
            $recipient = User::find($id);
            if (! $recipient) {
                continue;
            }
            $this->send($recipient, [
                'type' => $type, 'actor_id' => $actor->id, 'post_id' => $post->id, 'comment_id' => $comment->id,
                'title' => $type === 'feed_reply' ? 'Ответ на комментарий' : 'Новый комментарий',
                'message' => $actor->username.($type === 'feed_reply' ? ' ответил на твой комментарий.' : ' прокомментировал твою запись.'),
                'note' => Str::limit($comment->body, 160), 'url' => '/feed/posts/'.$post->id.'?comments=1',
            ]);
        }
    }

    private function send(User $recipient, array $data): void
    {
        $data['body'] = $data['message'];
        $notification = new FeedActivityNotification($data);
        $recipient->notify($notification);
    }
}
