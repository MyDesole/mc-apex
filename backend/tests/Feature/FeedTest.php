<?php

namespace Tests\Feature;

use App\Domains\Chat\Models\Message;
use App\Domains\Chat\Services\ChatCardService;
use App\Domains\Clan\Models\Clan;
use App\Domains\Clan\Models\ClanMember;
use App\Domains\Feed\Events\FeedChanged;
use App\Domains\Feed\Models\FeedComment;
use App\Domains\Feed\Models\FeedLike;
use App\Domains\Feed\Models\FeedPost;
use App\Domains\Feed\Services\FeedRecommender;
use App\Domains\Friends\Models\Friendship;
use App\Domains\Moderation\Models\Report;
use App\Domains\Moderation\Services\ReportService;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Http\UploadedFile;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Storage;
use Tests\TestCase;

class FeedTest extends TestCase
{
    use RefreshDatabase;

    private function player(): User
    {
        return User::factory()->create(['role' => 'user']);
    }

    private function makePost(User $user, array $data = []): FeedPost
    {
        $post = FeedPost::create(['user_id' => $user->id, 'body' => 'Публикация', ...$data]);
        if (isset($data['created_at'])) {
            $post->forceFill(['created_at' => $data['created_at']])->save();
        }

        return $post;
    }

    private function clan(User $leader): Clan
    {
        $clan = Clan::create(['leader_id' => $leader->id, 'name' => 'Clan '.$leader->id, 'tag' => 'T'.$leader->id]);
        ClanMember::create(['clan_id' => $clan->id, 'user_id' => $leader->id, 'role' => 'leader']);

        return $clan;
    }

    public function test_public_feed_and_personal_wall_keep_clan_posts_separate(): void
    {
        $player = $this->player();
        $clan = $this->clan($player);
        $personal = $this->makePost($player);
        $group = $this->makePost($player, ['clan_id' => $clan->id]);
        $this->getJson('/api/feed/posts?sort=new')->assertOk()->assertJsonCount(2, 'posts')->assertJsonPath('posts.0.id', $group->id);
        $this->getJson('/api/feed/posts?user_id='.$player->id)->assertOk()->assertJsonCount(1, 'posts')->assertJsonPath('posts.0.id', $personal->id);
        $this->getJson('/api/feed/posts?clan_id='.$clan->id)->assertOk()->assertJsonCount(1, 'posts')->assertJsonPath('posts.0.clan.name', $clan->name);
        $this->getJson('/api/feed/posts/'.$personal->id)->assertOk()->assertJsonPath('post.can_delete', false);
        $this->postJson('/api/feed/posts', ['body' => 'Без входа'])->assertUnauthorized();
    }

    public function test_post_requires_content_but_allows_exactly_one_image_without_text(): void
    {
        Storage::fake('local');
        $player = $this->player();
        $this->actingAs($player);
        $this->postJson('/api/feed/posts', [])->assertUnprocessable();
        $this->postJson('/api/feed/posts', ['body' => '   '])->assertUnprocessable();
        $response = $this->postJson('/api/feed/posts', ['attachment' => UploadedFile::fake()->image('photo.png')])->assertCreated()
            ->assertJsonPath('post.body', '')->assertJsonPath('post.attachment.kind', 'image')->assertJsonPath('post.can_delete', true);
        $id = $response->json('post.id');
        $stored = FeedPost::findOrFail($id);
        Storage::disk('local')->assertExists($stored->attachment_path);
        $this->get('/api/feed/posts/'.$id.'/attachment')->assertOk()->assertHeader('Content-Type', 'image/png')->assertHeader('X-Content-Type-Options', 'nosniff');
        $this->postJson('/api/feed/posts', ['attachment' => [UploadedFile::fake()->image('one.png'), UploadedFile::fake()->image('two.png')]])->assertUnprocessable();
        $this->postJson('/api/feed/posts', ['attachment' => UploadedFile::fake()->createWithContent('script.svg', '<svg xmlns="http://www.w3.org/2000/svg"><script>alert(1)</script></svg>')])->assertUnprocessable();
        $this->travel(61)->seconds();
        $this->postJson('/api/feed/posts', ['body' => str_repeat('а', 5001)])->assertUnprocessable();
    }

    public function test_attachment_size_and_download_behavior(): void
    {
        Storage::fake('local');
        $this->actingAs($this->player());
        $this->postJson('/api/feed/posts', ['attachment' => UploadedFile::fake()->create('file.txt', 20481, 'text/plain')])->assertUnprocessable();
        $response = $this->postJson('/api/feed/posts', ['attachment' => UploadedFile::fake()->create('file.txt', 20480, 'text/plain')])->assertCreated();
        $this->get($response->json('post.attachment.url'))->assertOk()->assertHeader('Content-Disposition', 'attachment; filename=file.txt');
    }

    public function test_clan_publication_requires_leader_officer_or_news_permission(): void
    {
        $leader = $this->player();
        $clan = $this->clan($leader);
        $member = $this->player();
        $membership = ClanMember::create(['user_id' => $member->id, 'clan_id' => $clan->id, 'role' => 'member']);
        $this->actingAs($member)->getJson('/api/feed/publishers')->assertJsonCount(0, 'clans');
        $this->postJson('/api/feed/posts', ['body' => 'Подмена', 'clan_id' => $clan->id])->assertForbidden();
        $membership->update(['permissions' => ['news']]);
        $this->getJson('/api/feed/publishers')->assertJsonPath('clans.0.id', $clan->id);
        $custom = $this->postJson('/api/feed/posts', ['body' => 'Пост по праву', 'clan_id' => $clan->id])->assertCreated()->json('post.id');
        $membership->update(['permissions' => []]);
        $this->deleteJson('/api/feed/posts/'.$custom)->assertForbidden();
        $membership->update(['role' => 'officer']);
        $this->postJson('/api/feed/posts', ['body' => 'Пост офицера', 'clan_id' => $clan->id])->assertCreated();
        $this->actingAs($leader)->postJson('/api/feed/posts', ['body' => 'Пост лидера', 'clan_id' => $clan->id])->assertCreated();
        $clan->update(['is_banned' => true]);
        $this->postJson('/api/feed/posts', ['body' => 'Нельзя', 'clan_id' => $clan->id])->assertForbidden();
        $this->getJson('/api/feed/posts?clan_id='.$clan->id)->assertJsonCount(0, 'posts');
    }

    public function test_likes_are_idempotent_and_comments_have_ownership_checks(): void
    {
        $author = $this->player();
        $reader = $this->player();
        $post = $this->makePost($author);
        $this->actingAs($reader);
        $url = '/api/feed/posts/'.$post->id;
        $this->putJson($url.'/like')->assertOk()->assertJsonPath('likes_count', 1);
        $this->putJson($url.'/like')->assertOk()->assertJsonPath('likes_count', 1);
        $this->getJson($url)->assertJsonPath('post.liked', true);
        $this->deleteJson($url.'/like')->assertOk()->assertJsonPath('likes_count', 0);
        $comment = $this->postJson($url.'/comments', ['body' => 'Комментарий'])->assertCreated()->json('comment.id');
        $this->getJson($url.'/comments')->assertJsonPath('data.0.body', 'Комментарий');
        $this->postJson($url.'/comments', ['body' => str_repeat('a', 2001)])->assertUnprocessable();
        $this->actingAs($this->player())->deleteJson('/api/feed/comments/'.$comment)->assertForbidden();
        $this->actingAs($reader)->deleteJson($url)->assertForbidden();
        $this->actingAs($author)->deleteJson('/api/feed/comments/'.$comment)->assertOk();
    }

    public function test_repost_links_to_original_and_cannot_duplicate_or_reveal_deleted_content(): void
    {
        Storage::fake('local');
        $author = $this->player();
        $reader = $this->player();
        $source = $this->makePost($author, ['body' => 'Оригинал']);
        $this->actingAs($reader);
        $repost = $this->postJson('/api/feed/posts', ['original_post_id' => $source->id, 'body' => 'Смотрите!'])->assertCreated()
            ->assertJsonPath('post.original.body', 'Оригинал')->json('post.id');
        $this->postJson('/api/feed/posts', ['original_post_id' => $source->id])->assertUnprocessable();
        $this->postJson('/api/feed/posts', ['original_post_id' => $source->id, 'attachment' => UploadedFile::fake()->image('extra.png')])->assertUnprocessable();
        $this->getJson('/api/feed/posts/'.$source->id)->assertJsonPath('post.reposts_count', 1);
        $this->actingAs($author)->deleteJson('/api/feed/posts/'.$source->id)->assertOk();
        $this->getJson('/api/feed/posts/'.$source->id)->assertNotFound();
        $this->getJson('/api/feed/posts/'.$repost)->assertOk()->assertJsonPath('post.original', null)->assertJsonPath('post.is_repost', true);
        $this->postJson('/api/feed/posts', ['original_post_id' => $source->id])->assertNotFound();
    }

    public function test_personalized_feed_uses_friends_and_snapshots_and_new_order_stays_chronological(): void
    {
        $viewer = $this->player();
        $friend = $this->player();
        $other = $this->player();
        Friendship::create(['user_id' => $friend->id, 'friend_id' => $viewer->id, 'status' => 'accepted']);
        $friendsPost = $this->makePost($friend);
        $newest = $this->makePost($other);
        $this->actingAs($viewer);
        $first = $this->getJson('/api/feed/posts')->assertOk()->assertJsonPath('posts.0.id', $friendsPost->id);
        $this->getJson('/api/feed/posts?sort=new')->assertJsonPath('posts.0.id', $newest->id);
        $this->makePost($friend);
        $this->getJson('/api/feed/posts?snapshot='.$first->json('snapshot').'&page=1')->assertJsonCount(2, 'posts');
        $this->actingAs($other)->getJson('/api/feed/posts?snapshot='.$first->json('snapshot'))->assertUnprocessable();
    }

    public function test_banned_players_cannot_write_and_media_disappears_after_deletion(): void
    {
        Storage::fake('local');
        $author = $this->player();
        $this->actingAs($author);
        $response = $this->postJson('/api/feed/posts', ['attachment' => UploadedFile::fake()->image('photo.png')])->assertCreated();
        $id = $response->json('post.id');
        $path = FeedPost::find($id)->attachment_path;
        $this->deleteJson('/api/feed/posts/'.$id)->assertOk();
        Storage::disk('local')->assertMissing($path);
        $this->get('/api/feed/posts/'.$id.'/attachment')->assertNotFound();
        $author->update(['is_banned' => true]);
        $this->actingAs($author->fresh())->postJson('/api/feed/posts', ['body' => 'Бан'])->assertForbidden();
    }

    public function test_video_attachment_supports_byte_range_requests(): void
    {
        Storage::fake('local');
        $author = $this->player();
        $bytes = hex2bin('000000206674797069736f6d0000020069736f6d69736f32617663316d703431').str_repeat('x', 256);
        $response = $this->actingAs($author)->postJson('/api/feed/posts', ['attachment' => UploadedFile::fake()->createWithContent('clip.mp4', $bytes)])
            ->assertCreated()->assertJsonPath('post.attachment.kind', 'video');
        $this->withHeader('Range', 'bytes=0-31')->get($response->json('post.attachment.url'))->assertStatus(206)
            ->assertHeader('Content-Range', 'bytes 0-31/'.strlen($bytes));
    }

    public function test_shared_post_links_become_live_cards_and_removed_posts_do_not_leak(): void
    {
        $post = $this->makePost($this->player(), ['body' => 'Всем привет']);
        $message = new Message(['kind' => 'text', 'body' => 'https://mc-apex.ru/feed/posts/'.$post->id]);
        $message->id = 1;
        app(ChatCardService::class)->attach(collect([$message]), null);
        $this->assertSame('post', $message->getRelation('linkCards')[0]['type']);
        $this->assertSame('Всем привет', $message->getRelation('linkCards')[0]['excerpt']);
        $post->delete();
        app(ChatCardService::class)->attach(collect([$message]), null);
        $this->assertCount(0, $message->getRelation('linkCards'));
    }

    public function test_nickname_cosmetics_and_threaded_replies_are_preserved(): void
    {
        $author = $this->player();
        $author->forceFill(['name_effect' => 'wave', 'name_icon' => 'crown'])->save();
        $clan = $this->clan($author);
        $reader = $this->player();
        $post = $this->makePost($author);
        $otherPost = $this->makePost($reader);
        $this->getJson("/api/feed/posts/{$post->id}")->assertOk()
            ->assertJsonPath('post.author.name_effect', 'wave')->assertJsonPath('post.author.name_icon', 'crown')->assertJsonPath('post.author.clan_tag', $clan->tag);
        $root = $this->actingAs($author)->postJson("/api/feed/posts/{$post->id}/comments", ['body' => 'Первый'])
            ->assertCreated()->assertJsonPath('comment.author.name_effect', 'wave')->assertJsonPath('comment.author.clan_tag', $clan->tag)->json('comment.id');
        $reply = $this->actingAs($reader)->postJson("/api/feed/posts/{$post->id}/comments", ['body' => 'Ответ', 'parent_id' => $root])
            ->assertCreated()->assertJsonPath('comment.parent_id', $root)->assertJsonPath('comment.reply_to.username', $author->username)->json('comment.id');
        $this->actingAs($author)->postJson("/api/feed/posts/{$post->id}/comments", ['body' => 'Ответ на ответ', 'parent_id' => $reply])
            ->assertCreated()->assertJsonPath('comment.parent_id', $root)->assertJsonPath('comment.reply_to.username', $reader->username);
        $this->getJson("/api/feed/posts/{$post->id}/comments")->assertOk()->assertJsonCount(1, 'data')->assertJsonPath('data.0.replies_count', 2);
        $this->getJson("/api/feed/posts/{$post->id}/comments?parent_id={$root}")->assertOk()->assertJsonCount(2, 'data')->assertJsonPath('data.0.id', $reply);
        $this->postJson("/api/feed/posts/{$otherPost->id}/comments", ['body' => 'Чужая ветка', 'parent_id' => $root])->assertNotFound();
        $this->getJson("/api/feed/posts/{$otherPost->id}/comments?parent_id={$root}")->assertNotFound();
        $this->actingAs($reader)->deleteJson("/api/feed/comments/{$root}")->assertForbidden();
        $this->actingAs($author)->deleteJson("/api/feed/comments/{$root}")->assertOk()->assertJsonPath('deleted_count', 3);
        $this->getJson("/api/feed/posts/{$post->id}")->assertJsonPath('post.comments_count', 0);
        $this->assertDatabaseCount('feed_comments', 0);
    }

    public function test_unverified_hourly_limit_covers_clan_reposts_and_deleted_posts(): void
    {
        $writer = $this->player();
        $clan = $this->clan($writer);
        $source = $this->makePost($this->player());
        $this->actingAs($writer);
        $first = $this->postJson('/api/feed/posts', ['body' => 'Один'])->assertCreated()->json('post.id');
        $this->postJson('/api/feed/posts', ['body' => 'Два', 'clan_id' => $clan->id])->assertCreated();
        $this->postJson('/api/feed/posts', ['original_post_id' => $source->id])->assertCreated();
        $this->deleteJson("/api/feed/posts/{$first}")->assertOk();
        $this->postJson('/api/feed/posts', ['body' => 'Четыре'])->assertStatus(429)->assertHeader('Retry-After');
        $this->travel(61)->minutes();
        $this->postJson('/api/feed/posts', ['body' => 'Снова можно'])->assertCreated();
    }

    public function test_verified_publisher_is_not_subject_to_three_posts_per_hour(): void
    {
        $writer = $this->player();
        $writer->forceFill(['is_verified' => true])->save();
        $this->actingAs($writer);
        for ($i = 0; $i < 4; $i++) {
            $this->postJson('/api/feed/posts', ['body' => 'Пост '.$i])->assertCreated();
        }
    }

    public function test_post_reports_reach_moderation_and_can_remove_the_post(): void
    {
        $author = $this->player();
        $reader = $this->player();
        $post = $this->makePost($author, ['body' => 'Нарушение']);
        $this->actingAs($author)->postJson('/api/reports', ['type' => 'feed_post', 'id' => $post->id, 'reason' => 'spam'])->assertUnprocessable();
        $reportId = $this->actingAs($reader)->postJson('/api/reports', ['type' => 'feed_post', 'id' => $post->id, 'reason' => 'spam', 'comment' => 'Спам'])
            ->assertCreated()->json('report.id');
        $this->postJson('/api/reports', ['type' => 'feed_post', 'id' => $post->id, 'reason' => 'spam'])->assertUnprocessable();
        $report = Report::findOrFail($reportId);
        $this->assertSame('Нарушение', $report->snapshot);
        $this->assertSame($author->id, $report->target_user_id);
        $moderator = $this->player();
        app(ReportService::class)->resolve($report, $moderator, 'remove_content', 'Спам');
        $this->assertSoftDeleted('feed_posts', ['id' => $post->id]);
        $this->assertSame('resolved', $report->fresh()->status);
        $this->getJson("/api/feed/posts/{$post->id}")->assertNotFound();
        $this->postJson('/api/reports', ['type' => 'feed_post', 'id' => $post->id, 'reason' => 'spam'])->assertNotFound();
    }

    public function test_views_are_unique_per_reader_and_ignore_author_previews(): void
    {
        $author = $this->player();
        $reader = $this->player();
        $post = $this->makePost($author);
        $this->actingAs($author)->postJson("/api/feed/posts/{$post->id}/view")->assertOk()->assertJsonPath('views_count', 0);
        $this->actingAs($reader)->postJson("/api/feed/posts/{$post->id}/view")->assertOk()->assertJsonPath('views_count', 1);
        $this->postJson("/api/feed/posts/{$post->id}/view")->assertOk()->assertJsonPath('views_count', 1);
        $this->getJson("/api/feed/posts/{$post->id}")->assertJsonPath('post.views_count', 1);
        $this->assertDatabaseCount('feed_post_views', 1);
        $post->delete();
        $this->postJson("/api/feed/posts/{$post->id}/view")->assertNotFound();
    }

    public function test_guest_views_use_anonymous_hash_without_storing_ip_or_user_agent(): void
    {
        $post = $this->makePost($this->player());
        $this->withHeaders(['User-Agent' => 'Guest browser'])->postJson("/api/feed/posts/{$post->id}/view")->assertOk()->assertJsonPath('views_count', 1);
        $this->postJson("/api/feed/posts/{$post->id}/view")->assertOk()->assertJsonPath('views_count', 1);
        $this->withHeaders(['User-Agent' => 'Another browser'])->postJson("/api/feed/posts/{$post->id}/view")->assertOk()->assertJsonPath('views_count', 2);
        $hash = DB::table('feed_post_views')->value('viewer_hash');
        $this->assertMatchesRegularExpression('/^[a-f0-9]{64}$/', $hash);
    }

    public function test_likes_list_is_paginated_and_preserves_user_cosmetics(): void
    {
        $author = $this->player();
        $post = $this->makePost($author);
        $reader = $this->player();
        $reader->forceFill(['name_effect' => 'wave'])->save();
        for ($i = 0; $i < 20; $i++) {
            FeedLike::create(['post_id' => $post->id, 'user_id' => $this->player()->id, 'created_at' => now()]);
        }
        $this->actingAs($reader)->putJson("/api/feed/posts/{$post->id}/like")->assertOk();
        $this->getJson("/api/feed/posts/{$post->id}/likes")->assertOk()->assertJsonCount(20, 'data')
            ->assertJsonPath('total', 21)->assertJsonPath('data.0.id', $reader->id)->assertJsonPath('data.0.name_effect', 'wave');
        $this->getJson("/api/feed/posts/{$post->id}/likes?page=2")->assertOk()->assertJsonCount(1, 'data');
        $this->deleteJson("/api/feed/posts/{$post->id}/like")->assertOk();
        $this->getJson("/api/feed/posts/{$post->id}/likes")->assertJsonPath('total', 20);
        $post->delete();
        $this->getJson("/api/feed/posts/{$post->id}/likes")->assertNotFound();
    }

    public function test_feed_activity_notifies_the_right_people_without_self_or_duplicate_alerts(): void
    {
        $author = $this->player();
        $actor = $this->player();
        $other = $this->player();
        $post = $this->makePost($author);
        $url = "/api/feed/posts/{$post->id}";
        $this->actingAs($actor)->putJson($url.'/like')->assertOk();
        $this->putJson($url.'/like')->assertOk();
        $this->deleteJson($url.'/like')->assertOk();
        $this->putJson($url.'/like')->assertOk();
        $this->assertSame(1, $author->notifications()->count());
        $this->assertSame('feed_like', $author->notifications()->first()->data['type']);
        $this->actingAs($author)->putJson($url.'/like')->assertOk();
        $root = $this->postJson($url.'/comments', ['body' => 'Мой комментарий'])->assertCreated()->json('comment.id');
        $this->assertSame(1, $author->notifications()->count());
        $this->actingAs($actor)->postJson($url.'/comments', ['body' => 'Ответ автору', 'parent_id' => $root])->assertCreated();
        $this->assertSame(2, $author->notifications()->count());
        $this->assertSame(1, $author->notifications()->where('data->type', 'feed_reply')->count());
        $actorRoot = $this->postJson($url.'/comments', ['body' => 'Другой корень'])->assertCreated()->json('comment.id');
        $this->actingAs($other)->postJson($url.'/comments', ['body' => 'Ответ комментатору', 'parent_id' => $actorRoot])->assertCreated();
        $this->assertSame(4, $author->notifications()->count());
        $this->assertSame(1, $actor->notifications()->count());
        $data = $actor->notifications()->first()->data;
        $this->assertSame('feed_reply', $data['type']);
        $this->assertSame('/feed/posts/'.$post->id.'?comments=1', $data['url']);
        $this->assertSame(0, $other->notifications()->count());
    }

    public function test_daily_likes_lead_recommendations_even_for_older_posts_outside_recent_window(): void
    {
        $author = $this->player();
        $leader = $this->makePost($author, ['created_at' => now()->subDays(3)]);
        $oldPopular = $this->makePost($author, ['created_at' => now()->subDays(2)]);
        foreach (range(1, 5) as $i) {
            $reader = $this->player();
            FeedLike::create(['post_id' => $oldPopular->id, 'user_id' => $reader->id, 'created_at' => now()->subHours(25)]);
            if ($i <= 3) {
                FeedLike::create(['post_id' => $leader->id, 'user_id' => $reader->id, 'created_at' => now()]);
            }
        }
        $noise = [];
        foreach (range(1, 501) as $i) {
            $noise[] = ['user_id' => $author->id, 'body' => 'Новее', 'created_at' => now(), 'updated_at' => now()];
        }
        FeedPost::insert($noise);
        $this->getJson('/api/feed/posts?sort=recommended')->assertOk()->assertJsonPath('posts.0.id', $leader->id);
        $newest = FeedPost::latest('id')->value('id');
        $this->getJson('/api/feed/posts?sort=new')->assertJsonPath('posts.0.id', $newest);
        $this->travel(25)->hours();
        $this->getJson('/api/feed/posts?sort=recommended')->assertOk()->assertJsonPath('posts.0.id', $newest);
    }

    public function test_live_sync_is_bounded_and_omits_deleted_or_hidden_posts(): void
    {
        $writer = $this->player();
        $one = $this->makePost($writer);
        $deleted = $this->makePost($writer);
        $deleted->delete();
        $clan = $this->clan($writer);
        $hidden = $this->makePost($writer, ['clan_id' => $clan->id]);
        $clan->update(['is_banned' => true]);
        $this->getJson('/api/feed/sync?'.http_build_query(['ids' => [$one->id, $deleted->id, $hidden->id]]))
            ->assertOk()->assertJsonCount(1, 'posts')->assertJsonPath('posts.0.id', $one->id);
        $this->getJson('/api/feed/sync?'.http_build_query(['ids' => range(1, 101)]))->assertUnprocessable();
        $event = new FeedChanged($one->id, 'comment', 55);
        $this->assertSame(['post_id' => $one->id, 'kind' => 'comment', 'parent_id' => 55], $event->broadcastWith());
        $this->assertSame('feed', $event->broadcastOn()[0]->name);
    }

    public function test_friends_feed_contains_only_accepted_friends_personal_posts_in_both_directions(): void
    {
        $viewer = $this->player();
        $friend = $this->player();
        $otherFriend = $this->player();
        $pending = $this->player();
        Friendship::create(['user_id' => $viewer->id, 'friend_id' => $friend->id, 'status' => 'accepted']);
        Friendship::create(['user_id' => $otherFriend->id, 'friend_id' => $viewer->id, 'status' => 'accepted']);
        Friendship::create(['user_id' => $viewer->id, 'friend_id' => $pending->id, 'status' => 'pending']);
        $first = $this->makePost($friend);
        $second = $this->makePost($otherFriend);
        $clan = $this->clan($friend);
        $clanPost = $this->makePost($friend, ['clan_id' => $clan->id]);
        $this->makePost($pending);
        $this->makePost($viewer);
        $this->makePost($this->player());
        $this->getJson('/api/feed/posts?sort=friends')->assertUnauthorized();
        $this->actingAs($viewer)->getJson('/api/feed/posts?sort=friends')->assertOk()->assertJsonCount(2, 'posts')->assertJsonPath('posts.0.id', $second->id)->assertJsonPath('posts.1.id', $first->id);
        Friendship::where('user_id', $viewer->id)->where('friend_id', $friend->id)->delete();
        $this->getJson('/api/feed/sync?'.http_build_query(['sort' => 'friends', 'ids' => [$first->id, $second->id, $clanPost->id]]))->assertOk()->assertJsonCount(1, 'posts')->assertJsonPath('posts.0.id', $second->id);
    }

    public function test_recommendations_reduce_seen_posts_and_learn_from_distinct_comment_interactions(): void
    {
        $viewer = $this->player();
        $preferred = $this->player();
        $unknown = $this->player();
        $older = $this->makePost($preferred, ['created_at' => now()->subDay()]);
        FeedComment::create(['post_id' => $older->id, 'user_id' => $viewer->id, 'body' => 'Интересно']);
        $preferredPost = $this->makePost($preferred);
        $newer = $this->makePost($unknown);
        $service = app(FeedRecommender::class);
        $this->assertSame($preferredPost->id, $service->rank($viewer)[0]);
        DB::table('feed_post_views')->insert(['post_id' => $preferredPost->id, 'viewer_hash' => hash_hmac('sha256', 'user:'.$viewer->id, config('app.key')), 'created_at' => now()]);
        $this->assertSame($newer->id, $service->rank($viewer)[0]);
        $this->assertSame($newer->id, $service->rank(null)[0]);
    }

    public function test_recommendations_diversify_publishers_without_dropping_posts(): void
    {
        $writer = $this->player();
        $other = $this->player();
        $alternative = $this->makePost($other, ['created_at' => now()->subHour()]);
        foreach (range(1, 8) as $i) {
            $this->makePost($writer);
        }
        $rank = app(FeedRecommender::class)->rank(null);
        $this->assertCount(9, $rank);
        $this->assertCount(9, array_unique($rank));
        $this->assertLessThan(3, array_search($alternative->id, $rank));
    }

    public function test_recommendation_candidate_cache_avoids_recounting_the_global_pool(): void
    {
        $this->makePost($this->player());
        $service = app(FeedRecommender::class);
        Cache::forget($service::POOL_CACHE);
        DB::enableQueryLog();
        DB::flushQueryLog();
        $first = $service->rank(null);
        $cold = count(DB::getQueryLog());
        DB::flushQueryLog();
        $second = $service->rank(null);
        $warm = count(DB::getQueryLog());
        DB::disableQueryLog();
        $this->assertSame($first, $second);
        $this->assertLessThan($cold, $warm);
    }

    public function test_edits_are_author_only_preserve_attachments_and_do_not_create_activity(): void
    {
        $author = $this->player();
        $other = $this->player();
        $post = $this->makePost($author, ['attachment_path' => 'feed/keep.png', 'attachment_mime' => 'image/png']);
        $comment = $post->comments()->create(['user_id' => $author->id, 'body' => 'Первый текст']);
        $this->actingAs($other)->putJson('/api/feed/posts/'.$post->id, ['body' => 'Подмена'])->assertForbidden();
        $this->putJson('/api/feed/comments/'.$comment->id, ['body' => 'Подмена'])->assertForbidden();
        $this->actingAs($author)->putJson('/api/feed/posts/'.$post->id, ['body' => 'Исправлено', 'user_id' => $other->id, 'attachment_path' => 'changed'])->assertOk()
            ->assertJsonPath('post.body', 'Исправлено')->assertJsonPath('post.can_edit', true)->assertJsonStructure(['post' => ['edited_at']]);
        $this->assertNotNull($post->fresh()->edited_at);
        $this->assertEquals($author->id, $post->fresh()->user_id);
        $this->assertEquals('feed/keep.png', $post->fresh()->attachment_path);
        $this->putJson('/api/feed/comments/'.$comment->id, ['body' => 'Новый комментарий'])->assertOk()->assertJsonPath('comment.body', 'Новый комментарий');
        $this->assertNotNull($comment->fresh()->edited_at);
        $this->assertDatabaseCount('notifications', 0);
        $this->assertDatabaseCount('feed_comments', 1);
        $this->putJson('/api/feed/comments/'.$comment->id, ['body' => '  '])->assertUnprocessable();
        $this->putJson('/api/feed/comments/'.$comment->id, ['body' => str_repeat('а', 2001)])->assertUnprocessable();
        $this->putJson('/api/feed/posts/'.$post->id, ['body' => ''])->assertOk(); // image-only remains valid
        $plain = $this->makePost($author);
        $this->putJson('/api/feed/posts/'.$plain->id, ['body' => '  '])->assertUnprocessable();
        $this->putJson('/api/feed/posts/'.$plain->id, ['body' => str_repeat('я', 5001)])->assertUnprocessable();
        $this->putJson('/api/feed/posts/'.$plain->id, ['body' => $plain->body])->assertOk()->assertJsonPath('post.edited_at', null);
    }

    public function test_clan_editing_requires_original_author_and_current_publish_permission(): void
    {
        $author = $this->player();
        $clan = $this->clan($author);
        $post = $this->makePost($author, ['clan_id' => $clan->id]);
        $officer = $this->player();
        ClanMember::create(['clan_id' => $clan->id, 'user_id' => $officer->id, 'role' => 'officer']);
        $this->actingAs($officer)->putJson('/api/feed/posts/'.$post->id, ['body' => 'Чужой текст'])->assertForbidden();
        $this->actingAs($author)->putJson('/api/feed/posts/'.$post->id, ['body' => 'Свой текст'])->assertOk();
        ClanMember::where('user_id', $author->id)->delete();
        $this->putJson('/api/feed/posts/'.$post->id, ['body' => 'Уже без права'])->assertForbidden();
        $this->getJson('/api/feed/posts/'.$post->id)->assertOk()->assertJsonPath('post.can_edit', false);
    }

    public function test_following_is_private_idempotent_and_separates_personal_and_clan_publishers(): void
    {
        $reader = $this->player();
        $author = $this->player();
        $other = $this->player();
        $clan = $this->clan($author);
        $personal = $this->makePost($author);
        $group = $this->makePost($author, ['clan_id' => $clan->id]);
        $this->makePost($other);
        $this->getJson('/api/feed/posts?sort=following')->assertUnauthorized();
        $this->putJson('/api/feed/preferences', ['kind' => 'follow_user', 'target_id' => $author->id])->assertUnauthorized();
        $this->actingAs($reader);
        foreach ([1, 2] as $_) {
            $this->putJson('/api/feed/preferences', ['kind' => 'follow_user', 'target_id' => $author->id])->assertOk();
        }
        $this->assertDatabaseCount('feed_preferences', 1);
        $this->getJson('/api/feed/posts?sort=following')->assertOk()->assertJsonCount(1, 'posts')->assertJsonPath('posts.0.id', $personal->id)->assertJsonPath('posts.0.following', true);
        $this->putJson('/api/feed/preferences', ['kind' => 'follow_clan', 'target_id' => $clan->id])->assertOk();
        $this->getJson('/api/feed/posts?sort=following')->assertOk()->assertJsonCount(2, 'posts');
        $this->deleteJson('/api/feed/preferences', ['kind' => 'follow_user', 'target_id' => $author->id])->assertOk();
        $this->getJson('/api/feed/posts?sort=following')->assertOk()->assertJsonCount(1, 'posts')->assertJsonPath('posts.0.id', $group->id);
        $this->actingAs($other)->getJson('/api/feed/posts?sort=following')->assertOk()->assertJsonCount(0, 'posts');
        $this->putJson('/api/feed/preferences', ['kind' => 'follow_user', 'target_id' => $other->id])->assertUnprocessable();
        $this->putJson('/api/feed/preferences', ['kind' => 'unknown', 'target_id' => 1])->assertUnprocessable();
        $this->putJson('/api/feed/preferences', ['kind' => 'follow_user', 'target_id' => 999999])->assertNotFound();
    }

    public function test_hidden_publishers_and_posts_stay_out_of_recommendations_sync_and_reposts(): void
    {
        $reader = $this->player();
        $author = $this->player();
        $other = $this->player();
        $clan = $this->clan($author);
        $personal = $this->makePost($author);
        $group = $this->makePost($author, ['clan_id' => $clan->id]);
        $repost = $this->makePost($other, ['is_repost' => true, 'original_post_id' => $personal->id]);
        $remaining = $this->makePost($other);
        $this->actingAs($reader);
        $snapshot = $this->getJson('/api/feed/posts')->assertOk()->json('snapshot');
        $this->putJson('/api/feed/preferences', ['kind' => 'hide_user', 'target_id' => $author->id])->assertOk();
        foreach (['sort=new', 'sort=recommended', 'snapshot='.$snapshot.'&page=1'] as $filter) {
            $ids = $this->getJson('/api/feed/posts?'.$filter)->assertOk()->json('posts.*.id');
            $this->assertNotContains($personal->id, $ids);
            $this->assertNotContains($repost->id, $ids);
            $this->assertContains($group->id, $ids);
            $this->assertContains($remaining->id, $ids);
        }
        $this->getJson('/api/feed/sync?'.http_build_query(['ids' => [$personal->id, $repost->id, $group->id]]))->assertOk()->assertJsonCount(1, 'posts')->assertJsonPath('posts.0.id', $group->id);
        // Explicit navigation to the profile or a permalink is still possible.
        $this->getJson('/api/feed/posts?user_id='.$author->id)->assertOk()->assertJsonCount(1, 'posts');
        $this->getJson('/api/feed/posts/'.$personal->id)->assertOk();
        $this->putJson('/api/feed/preferences', ['kind' => 'hide_clan', 'target_id' => $clan->id])->assertOk();
        $this->putJson('/api/feed/preferences', ['kind' => 'hide_post', 'target_id' => $remaining->id])->assertOk();
        $this->getJson('/api/feed/posts?sort=new')->assertOk()->assertJsonCount(0, 'posts');
        $this->getJson('/api/feed/preferences')->assertOk()->assertJsonCount(2, 'hidden');
        $this->deleteJson('/api/feed/preferences', ['kind' => 'hide_user', 'target_id' => $author->id])->assertOk();
        $this->getJson('/api/feed/posts?sort=new')->assertOk()->assertJsonCount(2, 'posts');
        $this->actingAs($other)->getJson('/api/feed/posts?sort=new')->assertOk()->assertJsonCount(4, 'posts');
        $this->getJson('/api/feed/preferences')->assertOk()->assertJsonCount(0, 'hidden');
    }

    public function test_following_boosts_recommendations_and_hide_post_overrides_follow(): void
    {
        $reader = $this->player();
        $author = $this->player();
        $other = $this->player();
        $preferred = $this->makePost($author);
        $newer = $this->makePost($other);
        $this->actingAs($reader)->putJson('/api/feed/preferences', ['kind' => 'follow_user', 'target_id' => $author->id])->assertOk();
        $this->getJson('/api/feed/posts')->assertOk()->assertJsonPath('posts.0.id', $preferred->id);
        $this->putJson('/api/feed/preferences', ['kind' => 'hide_post', 'target_id' => $preferred->id])->assertOk();
        $this->getJson('/api/feed/posts?sort=following')->assertOk()->assertJsonCount(0, 'posts');
        $this->getJson('/api/feed/posts')->assertOk()->assertJsonCount(1, 'posts')->assertJsonPath('posts.0.id', $newer->id);
        $this->getJson('/api/feed/sync?'.http_build_query(['ids' => [$preferred->id, $newer->id], 'sort' => 'following']))->assertOk()->assertJsonCount(0, 'posts');
    }
}
