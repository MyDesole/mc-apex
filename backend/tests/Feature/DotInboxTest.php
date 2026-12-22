<?php

namespace Tests\Feature;

use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Tests\TestCase;

class DotInboxTest extends TestCase
{
    use RefreshDatabase;

    private const OWNER = '/api/dot-inbox';

    private const SERVICE = '/api/dot-inbox/service';

    private function configureInbox(): array
    {
        $owner = User::factory()->create(['username' => 'MyDesole']);
        $token = str_repeat('a', 64);
        config(['dot_inbox.owner_id' => $owner->id, 'dot_inbox.token_sha256' => hash('sha256', $token)]);

        return [$owner, $token];
    }

    public function test_it_is_closed_without_configuration_or_credentials(): void
    {
        $owner = User::factory()->create();
        $this->getJson(self::OWNER)->assertUnauthorized();
        $this->getJson(self::SERVICE)->assertNotFound();
        $this->actingAs($owner)->getJson(self::OWNER)->assertNotFound();
        [$configuredOwner, $token] = $this->configureInbox();
        $this->actingAs($configuredOwner)->getJson(self::SERVICE)->assertNotFound();
        $this->withToken(str_repeat('b', 64))->getJson(self::SERVICE)->assertNotFound();
        $this->actingAs($owner)->postJson(self::OWNER, ['body' => 'no'])->assertNotFound();
        $this->actingAs($owner)->getJson(self::OWNER)->assertNotFound();
        $this->assertDatabaseCount('dot_inbox_messages', 0);
    }

    public function test_owner_can_send_and_service_can_poll_without_a_user_session(): void
    {
        [$owner, $token] = $this->configureInbox();
        $id = $this->actingAs($owner)->postJson(self::OWNER, ['body' => 'Привет'])
            ->assertCreated()->json('id');
        $this->app['auth']->forgetGuards();

        $this->withToken($token)->getJson(self::OWNER)->assertUnauthorized();
        $this->getJson(self::SERVICE . '?after_id=0')->assertOk()
            ->assertHeader('Cache-Control', 'no-store, private')
            ->assertJsonPath('messages.0.body', 'Привет')
            ->assertJsonPath('has_more', false);
        $this->getJson(self::SERVICE . '?after_id=' . $id)->assertOk()->assertJsonCount(0, 'messages');
        $this->postJson(self::SERVICE, ['body' => 'Ответ'])->assertCreated();
        $this->getJson(self::SERVICE)->assertOk()->assertJsonCount(1, 'messages');

        $this->actingAs($owner)->getJson(self::OWNER)->assertOk()
            ->assertJsonPath('messages.1.sender', 'dot')->assertJsonPath('messages.1.body', 'Ответ');
    }

    public function test_token_rotation_revokes_previous_access_and_payload_is_validated(): void
    {
        [, $token] = $this->configureInbox();
        $this->withToken($token)->postJson(self::SERVICE, ['body' => '   '])->assertUnprocessable();
        $this->getJson(self::SERVICE . '?after_id=-1')->assertUnprocessable();
        config(['dot_inbox.token_sha256' => hash('sha256', str_repeat('c', 64))]);
        $this->getJson(self::SERVICE)->assertNotFound();
    }
}
