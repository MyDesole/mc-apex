<?php

namespace Tests\Feature;

use App\Domains\Moderation\Models\ModerationLog;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Facades\Storage;
use Illuminate\Support\Str;
use Illuminate\Testing\TestResponse;
use Tests\TestCase;

final class DiscordTicketsTest extends TestCase
{
    use RefreshDatabase;

    private const AUTHOR = '123456789012345678';

    private const STAFF = '223456789012345678';

    private const MESSAGE = '323456789012345678';

    private const KEY = 'test-discord-tickets';

    protected function setUp(): void
    {
        parent::setUp();
        config(['services.discord.bot_key' => self::KEY, 'app.frontend_url' => 'https://mc-apex.ru']);
    }

    public function test_both_origins_share_one_queue_and_emit_the_first_message_once(): void
    {
        $author = User::factory()->create(['discord_id' => self::AUTHOR]);
        $staff = User::factory()->create(['role' => 'moderator', 'discord_id' => self::STAFF]);

        $this->getJson('/api/discord/tickets')->assertForbidden();
        $this->botGet('/tickets/categories')->assertOk()->assertJsonCount(11, 'categories')
            ->assertJsonStructure(['categories' => [['key', 'label', 'description']]]);

        $site = $this->actingAs($author)->postJson('/api/support/tickets', [
            'category' => 'account', 'subject' => 'Доступ к аккаунту', 'body' => 'Сообщение с сайта',
        ])->assertCreated()->json('ticket.id');
        $discord = $this->createTicket()->assertCreated()
            ->assertJsonPath('ticket.source', 'discord')
            ->assertJsonPath('message.source', 'discord')->json('ticket.id');

        $this->actingAs($staff)->getJson('/api/admin/support')
            ->assertOk()->assertJsonCount(2, 'tickets')->assertJsonFragment(['id' => $discord]);
        $this->botGet('/tickets?status=open,claimed&limit=1')->assertOk()
            ->assertJsonPath('tickets.0.id', $site)->assertJsonPath('next_after_id', $site);
        $this->botGet('/tickets?after_id='.$site)->assertOk()
            ->assertJsonPath('tickets.0.id', $discord)->assertJsonPath('next_after_id', null);
        $this->botGet('/tickets/'.$site)->assertOk()
            ->assertJsonPath('ticket.url', 'https://mc-apex.ru/support/'.$site)
            ->assertJsonPath('ticket.author.discord_id', self::AUTHOR)
            ->assertJsonMissingPath('ticket.author.email')->assertJsonMissingPath('ticket.author.ip')
            ->assertJsonPath('messages.0.text', 'Сообщение с сайта');
        $this->botGet('/events')->assertOk()->assertJsonCount(2, 'events')
            ->assertJsonPath('events.0.type', 'ticket.created')
            ->assertJsonPath('events.0.data.message.source', 'site')
            ->assertJsonPath('events.0.data.message.text', 'Сообщение с сайта')
            ->assertJsonPath('events.1.type', 'ticket.created')
            ->assertJsonPath('events.1.data.message.source', 'discord');
    }

    public function test_replies_close_and_reopen_are_synced_and_staff_actions_are_audited(): void
    {
        $author = User::factory()->create(['discord_id' => self::AUTHOR]);
        $staff = User::factory()->create(['role' => 'moderator', 'discord_id' => self::STAFF]);
        $path = '/tickets/'.$this->createTicket()->assertCreated()->json('ticket.id');

        $this->actingAs($staff)->postJson('/api/admin/support/'.basename($path).'/messages', ['body' => 'Ответ на сайте'])
            ->assertOk()->assertJsonPath('ticket.status', 'answered');
        $this->botPost($path.'/messages', ['actor_discord_id' => self::AUTHOR, 'text' => 'Ответ в Discord', 'discord_message_id' => self::MESSAGE])
            ->assertCreated()->assertJsonPath('message.discord_message_id', self::MESSAGE);
        $this->botPost($path.'/close', ['actor_discord_id' => self::STAFF, 'reason' => 'Решено'])->assertOk()
            ->assertJsonPath('ticket.status', 'closed');
        $this->botGet('/tickets')->assertJsonCount(0, 'tickets');
        $this->actingAs($author)->postJson('/api/support'.$path.'/messages', ['body' => 'Есть уточнение'])
            ->assertOk()->assertJsonPath('ticket.status', 'open');
        $this->botGet('/tickets?status=claimed')->assertJsonPath('tickets.0.status', 'claimed');

        $this->botGet('/events')->assertOk()->assertJsonCount(7, 'events')
            ->assertJsonPath('events.1.type', 'ticket.claimed')
            ->assertJsonPath('events.1.data.ticket.assignee.discord_id', self::STAFF)
            ->assertJsonPath('events.2.type', 'ticket.message')->assertJsonPath('events.2.data.message.source', 'site')
            ->assertJsonPath('events.3.type', 'ticket.message')->assertJsonPath('events.3.data.message.source', 'discord')
            ->assertJsonPath('events.4.type', 'ticket.closed')
            ->assertJsonPath('events.4.data.closed_by.discord_id', self::STAFF)
            ->assertJsonPath('events.4.data.reason', 'Решено')
            ->assertJsonPath('events.5.type', 'ticket.reopened');
        $this->assertSame(['site', 'discord'], ModerationLog::where('subject_type', 'support_ticket')
            ->orderBy('id')->get()->map(fn (ModerationLog $log) => $log->details['source'])->all());
    }

    public function test_claim_and_reply_use_website_staff_permissions(): void
    {
        $author = User::factory()->create(['discord_id' => self::AUTHOR]);
        $staff = User::factory()->create(['role' => 'user', 'discord_id' => self::STAFF]);
        $second = User::factory()->create(['role' => 'user', 'discord_id' => '423456789012345678']);
        $outsider = User::factory()->create(['role' => 'moderator', 'discord_id' => '523456789012345678']);
        config(['dot_inbox.owner_id' => 99999]);
        DB::table('staff_permissions')->insert([
            ['user_id' => $staff->id, 'permission' => 'support'],
            ['user_id' => $second->id, 'permission' => 'support'],
        ]);
        $path = '/tickets/'.$this->createTicket()->assertCreated()->json('ticket.id');

        $this->botPost($path.'/claim', ['actor_discord_id' => $author->discord_id])->assertForbidden()->assertJsonPath('error.code', 'forbidden');
        $this->botPost($path.'/messages', ['actor_discord_id' => $outsider->discord_id, 'text' => 'Чужое обращение', 'discord_message_id' => self::MESSAGE])
            ->assertForbidden()->assertJsonPath('error.code', 'forbidden');
        $this->botPost($path.'/close', ['actor_discord_id' => $outsider->discord_id])->assertForbidden();
        $this->botPost($path.'/claim', ['actor_discord_id' => $staff->discord_id])->assertOk()->assertJsonPath('ticket.assignee.user_id', $staff->id);
        $this->botPost($path.'/claim', ['actor_discord_id' => $second->discord_id])->assertConflict()->assertJsonPath('error.code', 'conflict');
        $this->botPost($path.'/close', ['actor_discord_id' => self::AUTHOR])->assertOk();
        $this->botPost($path.'/claim', ['actor_discord_id' => self::STAFF])->assertConflict()->assertJsonPath('error.code', 'conflict');
    }

    public function test_ticket_ban_unlinked_account_and_shared_open_limit(): void
    {
        $this->createTicket()->assertForbidden()->assertJsonPath('error.code', 'not_linked');
        $author = User::factory()->create(['discord_id' => self::AUTHOR, 'support_banned' => true]);
        $this->createTicket()->assertForbidden()->assertJsonPath('error.code', 'ticket_banned');
        $author->forceFill(['support_banned' => false])->save();

        $this->actingAs($author)->postJson('/api/support/tickets', [
            'subject' => 'Обращение с сайта', 'body' => 'Первое обращение',
        ])->assertCreated();
        $this->createTicket()->assertCreated();
        $this->createTicket()->assertCreated();
        $this->createTicket()->assertTooManyRequests()->assertJsonPath('error.code', 'rate_limited');
    }

    public function test_every_mutation_can_be_replayed_without_duplicate_side_effects(): void
    {
        User::factory()->create(['discord_id' => self::AUTHOR]);
        User::factory()->create(['role' => 'moderator', 'discord_id' => self::STAFF]);
        $key = (string) Str::uuid();
        $created = $this->createTicket($key)->assertCreated();
        $this->createTicket($key)->assertCreated()->assertExactJson($created->json());
        $path = '/tickets/'.$created->json('ticket.id');
        $message = ['actor_discord_id' => self::AUTHOR, 'text' => 'Уточнение', 'discord_message_id' => self::MESSAGE];

        foreach ([
            'claim' => ['actor_discord_id' => self::STAFF],
            'messages' => $message,
            'close' => ['actor_discord_id' => self::AUTHOR],
        ] as $action => $data) {
            $key = (string) Str::uuid();
            $first = $this->botPost($path.'/'.$action, $data, $key)->assertSuccessful();
            $this->botPost($path.'/'.$action, $data, $key)->assertStatus($first->status())->assertExactJson($first->json());
        }

        $this->botPost($path.'/messages', $message)->assertOk()->assertJsonPath('message.discord_message_id', self::MESSAGE);
        $this->assertDatabaseCount('support_tickets', 1);
        $this->assertDatabaseCount('support_messages', 2);
        $this->assertDatabaseCount('discord_events', 4);
        $this->assertDatabaseCount('moderation_logs', 1);
    }

    public function test_a_message_without_a_discord_id_is_still_idempotent(): void
    {
        User::factory()->create(['discord_id' => self::AUTHOR]);
        $path = '/tickets/'.$this->createTicket()->assertCreated()->json('ticket.id').'/messages';
        $key = (string) Str::uuid();
        $data = ['actor_discord_id' => self::AUTHOR, 'text' => 'Сообщение без идентификатора Discord'];

        $first = $this->botPost($path, $data, $key)->assertCreated()->assertJsonMissingPath('message.discord_message_id');
        $this->botPost($path, $data, $key)->assertCreated()->assertExactJson($first->json());
        $this->assertDatabaseCount('support_messages', 2);
    }

    public function test_attachments_are_downloaded_checked_and_served_by_signed_site_links(): void
    {
        Storage::fake('local');
        Http::preventStrayRequests();
        $url = 'https://cdn.discordapp.com/attachments/123/456/note.txt?ex=123';
        Http::fake([
            $url => Http::response('A short text attachment'),
            'https://cdn.discordapp.com/attachments/123/456/oversized.txt' => Http::response('A short text', 200, ['Content-Length' => '12582913']),
            'https://cdn.discordapp.com/attachments/123/456/fake.txt' => Http::response('<html><body>Script</body></html>'),
            'https://cdn.discordapp.com/attachments/123/456/redirect.txt' => Http::response('', 302, ['Location' => 'http://127.0.0.1/']),
        ]);
        User::factory()->create(['discord_id' => self::AUTHOR]);
        $path = '/tickets/'.$this->createTicket()->assertCreated()->json('ticket.id').'/messages';
        $data = ['actor_discord_id' => self::AUTHOR, 'discord_message_id' => self::MESSAGE];

        foreach (['https://example.com/note.txt', str_replace('note.txt?ex=123', 'oversized.txt', $url),
            str_replace('note.txt?ex=123', 'fake.txt', $url), str_replace('note.txt?ex=123', 'redirect.txt', $url)] as $rejected) {
            $this->botPost($path, $data + ['attachments' => [['name' => 'note.txt', 'url' => $rejected]]])->assertBadRequest();
        }

        $link = $this->botPost($path, $data + ['attachments' => [['name' => 'note.txt', 'url' => $url]]])->assertCreated()
            ->assertJsonPath('message.attachments.0.name', 'note.txt')
            ->json('message.attachments.0.url');

        $this->get(explode('?', $link, 2)[0])->assertForbidden();
        $download = $this->get($link)->assertOk()->assertDownload('note.txt');
        $this->assertSame('A short text attachment', $download->streamedContent());
        $this->assertCount(1, Storage::disk('local')->allFiles('support'));
    }

    public function test_only_the_author_can_rate_a_closed_ticket_once_and_the_rating_is_shared(): void
    {
        $author = User::factory()->create(['discord_id' => self::AUTHOR]);
        $staff = User::factory()->create(['role' => 'moderator', 'discord_id' => self::STAFF]);
        $id = $this->createTicket()->assertCreated()->assertJsonPath('ticket.rating', null)->json('ticket.id');
        $path = '/tickets/'.$id;
        $rating = ['actor_discord_id' => self::AUTHOR, 'rating' => 4];
        $this->botPost($path.'/rating', $rating)->assertConflict()->assertJsonPath('error.code', 'conflict');
        $this->botPost($path.'/claim', ['actor_discord_id' => self::STAFF])->assertOk();
        $this->botPost($path.'/close', ['actor_discord_id' => self::STAFF])->assertOk();
        $this->botPost($path.'/rating', ['actor_discord_id' => self::STAFF, 'rating' => 5])
            ->assertForbidden()->assertJsonPath('error.code', 'forbidden');

        foreach ([0, 6, 2.5, '4', null, true] as $invalid) {
            $this->botPost($path.'/rating', ['actor_discord_id' => self::AUTHOR, 'rating' => $invalid])
                ->assertBadRequest()->assertJsonPath('error.code', 'validation');
        }
        $key = (string) Str::uuid();
        $this->botPost($path.'/rating', $rating, $key)->assertOk()->assertExactJson(['ticket_id' => $id, 'rating' => 4]);
        $this->botPost($path.'/rating', $rating, $key)->assertOk()->assertExactJson(['ticket_id' => $id, 'rating' => 4]);
        $this->botPost($path.'/rating', $rating)->assertConflict()->assertJsonPath('error.code', 'conflict');

        $this->botGet($path)->assertJsonPath('ticket.rating', 4);
        $this->actingAs($staff)->getJson('/api/admin/support/'.$id)->assertOk()->assertJsonPath('ticket.rating', 4)
            ->assertJsonPath('ticket.assignee_rating', ['count' => 1, 'average' => 4]);
        $this->actingAs($author)->getJson('/api/support/tickets/'.$id)->assertOk()->assertJsonPath('ticket.rating', 4);
        $this->postJson('/api/support/tickets/'.$id.'/rating', ['rating' => 5])->assertConflict();
        $this->assertDatabaseHas('support_tickets', ['id' => $id, 'rating' => 4]);
    }

    public function test_a_rating_submitted_on_the_site_is_final_for_the_discord_bot(): void
    {
        $author = User::factory()->create(['discord_id' => self::AUTHOR]);
        $other = User::factory()->create();
        $id = $this->createTicket()->assertCreated()->json('ticket.id');
        $site = '/api/support/tickets/'.$id;

        $this->actingAs($other)->postJson($site.'/rating', ['rating' => 5])->assertNotFound();
        $this->actingAs($author)->postJson($site.'/close')->assertOk();
        $this->postJson($site.'/rating', ['rating' => 5])->assertOk()->assertJsonPath('ticket.rating', 5);
        $this->botGet('/tickets/'.$id)->assertJsonPath('ticket.rating', 5);
        $this->botPost('/tickets/'.$id.'/rating', ['actor_discord_id' => self::AUTHOR, 'rating' => 4])->assertConflict();
    }

    public function test_new_categories_are_ordered_and_discord_tickets_keep_their_website_category(): void
    {
        $categories = $this->botGet('/tickets/categories')->assertOk()->json('categories');
        $this->assertSame([
            'account', 'tier_test', 'shop', 'clan', 'report', 'appeal', 'ss_appeal',
            'staff_apply', 'media_apply', 'bug', 'other',
        ], array_column($categories, 'key'));
        $new = [
            'report' => ['Жалоба на игрока', 'Нарушение правил: ник, время и доказательства'],
            'appeal' => ['Апелляция', 'Обжалование мута или бана'],
            'ss_appeal' => ['Апелляция проверки', 'Обжалование итога проверки на читы'],
            'staff_apply' => ['Заявка в персонал', 'Хелпер или проверяющий'],
            'media_apply' => ['Заявка на медиа', 'Медиа-статус для автора контента'],
        ];
        $author = User::factory()->create(['discord_id' => self::AUTHOR]);
        $this->actingAs($author);
        foreach ($new as $key => [$label, $description]) {
            $entry = array_values(array_filter($categories, fn ($category) => $category['key'] === $key))[0];
            $this->assertSame(['key' => $key, 'label' => $label, 'description' => $description], $entry);
            $id = $this->botPost('/tickets', [
                'actor_discord_id' => self::AUTHOR, 'category' => $key,
                'subject' => 'Обращение '.$label, 'text' => 'Подробности обращения',
            ])->assertCreated()->assertJsonPath('ticket.category', ['key' => $key, 'label' => $label])->json('ticket.id');
            $this->getJson('/api/support/tickets/'.$id)->assertOk()
                ->assertJsonPath('ticket.category', $key)->assertJsonPath('ticket.category_label', $label);
            $this->assertDatabaseHas('support_tickets', ['id' => $id, 'category' => $key, 'source' => 'discord']);
            $this->postJson('/api/support/tickets/'.$id.'/close')->assertOk();
        }
    }

    private function createTicket(?string $key = null): TestResponse
    {
        return $this->botPost('/tickets', [
            'actor_discord_id' => self::AUTHOR, 'category' => 'bug',
            'subject' => 'Ошибка сайта', 'text' => 'Описание ошибки сайта',
        ], $key);
    }

    private function botGet(string $path): TestResponse
    {
        return $this->getJson('/api/discord'.$path, ['X-Discord-Bot-Key' => self::KEY]);
    }

    private function botPost(string $path, array $data, ?string $key = null): TestResponse
    {
        return $this->postJson('/api/discord'.$path, $data, [
            'X-Discord-Bot-Key' => self::KEY, 'Idempotency-Key' => $key ?? (string) Str::uuid(),
        ]);
    }
}
