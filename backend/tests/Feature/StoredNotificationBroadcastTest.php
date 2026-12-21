<?php

namespace Tests\Feature;

use App\Domains\Feed\Notifications\FeedActivityNotification;
use App\Domains\Notifications\Events\NotificationCreated;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\DatabaseTruncation;
use Illuminate\Foundation\Testing\RefreshDatabaseState;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Event;
use Tests\TestCase;

final class StoredNotificationBroadcastTest extends TestCase
{
    use DatabaseTruncation;

    protected function beforeTruncatingDatabase(): void
    {
        RefreshDatabaseState::$migrated = false;
    }

    protected function tearDown(): void
    {
        RefreshDatabaseState::$migrated = false;
        parent::tearDown();
    }

    public function test_database_notifications_are_broadcast_to_recipient_only_after_commit(): void
    {
        $user = User::factory()->create();
        Event::fake([NotificationCreated::class]);

        DB::beginTransaction();
        $user->notify(new FeedActivityNotification(['type' => 'feed_like', 'title' => 'Новый лайк', 'body' => 'Игрок оценил запись', 'url' => '/feed']));
        Event::assertNotDispatched(NotificationCreated::class);
        DB::commit();

        $notification = $user->notifications()->firstOrFail();
        Event::assertDispatched(NotificationCreated::class, fn (NotificationCreated $event): bool => $event->userId === $user->id
            && $event->payload['id'] === $notification->id
            && $event->payload['title'] === 'Новый лайк'
            && $event->broadcastOn()[0]->name === 'private-App.Models.User.'.$user->id);
        Event::assertDispatchedTimes(NotificationCreated::class, 1);
    }

    public function test_rollback_does_not_send_a_notification_that_was_not_saved(): void
    {
        $user = User::factory()->create();
        Event::fake([NotificationCreated::class]);
        DB::beginTransaction();
        $user->notify(new FeedActivityNotification(['type' => 'feed_like', 'title' => 'Лайк']));
        DB::rollBack();

        Event::assertNotDispatched(NotificationCreated::class);
        $this->assertSame(0, $user->notifications()->count());
    }

    public function test_notification_history_and_read_actions_are_account_scoped(): void
    {
        $owner = User::factory()->create();
        $other = User::factory()->create();
        Event::fake([NotificationCreated::class]);
        $owner->notify(new FeedActivityNotification(['type' => 'feed_like', 'title' => 'Только владельцу']));
        $notification = $owner->notifications()->firstOrFail();
        $this->actingAs($other)->getJson('/api/notifications')->assertOk()->assertJsonCount(0, 'notifications.data');
        $this->postJson('/api/notifications/'.$notification->id.'/read')->assertNotFound();
        $this->actingAs($owner)->getJson('/api/notifications')->assertOk()->assertJsonPath('notifications.data.0.id', $notification->id);
        $this->postJson('/api/notifications/'.$notification->id.'/read')->assertOk()->assertJsonPath('unread_count', 0);
    }
}
