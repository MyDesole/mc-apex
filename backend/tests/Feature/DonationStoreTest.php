<?php

namespace Tests\Feature;

use App\Domains\Core\Models\SiteSetting;
use App\Domains\Minecraft\Models\MinecraftGrant;
use App\Domains\Minecraft\Services\ServerRankService;
use App\Domains\Shop\Services\DonationDocuments;
use App\Domains\Shop\Services\DonationSettings;
use App\Domains\Users\Models\User;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Storage;
use Tests\TestCase;

class DonationStoreTest extends TestCase
{
    use RefreshDatabase;

    private function configure(): User
    {
        $admin = User::factory()->create(['role' => 'admin', 'minecraft_username' => 'AdminOne']);
        app(DonationSettings::class)->save(['seller_name' => 'Иванов Иван Иванович', 'seller_inn' => '123456789012', 'seller_address' => 'Россия, г. Москва, адрес для обращений', 'support_email' => 'support@example.com', 'merchant_login' => 'apex', 'password1' => 'live-one', 'password2' => 'live-two', 'test_password1' => 'test-one', 'test_password2' => 'test-two', 'npd_confirmed' => true, 'receipts_confirmed' => true, 'provider_approved' => true, 'legal_approved' => true]);

        return $admin;
    }

    private function checkout(User $user, bool $test = true): array
    {
        return $this->actingAs($user)->postJson('/api/donate/checkout', ['rank' => 'vip', 'email' => 'buyer@example.com', 'accept_offer' => true, 'accept_data' => true, 'test' => $test])->assertCreated()->json();
    }

    private function paymentCallback(array $checkout, string $secret, string $sum = '150.000000'): array
    {
        $f = $checkout['fields'];

        return ['InvId' => $f['InvId'], 'OutSum' => $sum, 'Shp_mode' => $f['Shp_mode'], 'Shp_order' => $f['Shp_order'], 'SignatureValue' => hash('sha256', implode(':', [$sum, $f['InvId'], $secret, 'Shp_mode='.$f['Shp_mode'], 'Shp_order='.$f['Shp_order']]))];
    }

    public function test_unpublished_catalog_and_unfilled_documents_are_hidden(): void
    {
        $this->getJson('/api/donate')->assertNotFound();
        $this->getJson('/api/donate/documents/offer')->assertNotFound();
        $this->actingAs(User::factory()->create())->getJson('/api/donate')->assertNotFound();
        $this->getJson('/api/admin/donate')->assertForbidden();
    }

    public function test_offer_can_be_published_independently(): void
    {
        $disk = Storage::fake('local');
        $offer = ['title' => 'Оферта', 'version' => '1', 'sections' => []];
        $disk->put('donation-offer.json', json_encode($offer));
        $this->getJson('/api/donate/documents/offer')->assertOk()->assertExactJson($offer);
        $this->getJson('/api/donate/documents/seller')->assertNotFound();
        $this->getJson('/api/donate')->assertNotFound();
        $this->assertSame($offer, app(DonationDocuments::class)->all(app(DonationSettings::class)->get())['offer']);
    }

    public function test_catalog_publication_does_not_authorize_checkout(): void
    {
        $admin = User::factory()->create(['role' => 'admin']);
        $this->actingAs($admin)->putJson('/api/admin/donate', ['public_catalog' => true])->assertUnprocessable();
        $this->putJson('/api/admin/donate', ['public_catalog' => true, 'seller_name' => 'Иванов Иван Иванович', 'seller_inn' => '123456789012', 'seller_address' => 'https://example.com/support', 'support_email' => 'support@example.com'])->assertOk();
        auth()->forgetGuards();
        $this->getJson('/api/donate')->assertOk()->assertJsonPath('admin', false)->assertJsonPath('checkout_ready', false)->assertJsonPath('preview', true)->assertJsonCount(5, 'products');
        foreach (['seller', 'refunds', 'offer', 'privacy', 'consent'] as $slug) {
            $this->getJson('/api/donate/documents/'.$slug)->assertOk();
        }
        $input = ['rank' => 'vip', 'email' => 'buyer@example.com', 'accept_offer' => true, 'accept_data' => true];
        $this->actingAs(User::factory()->create())->postJson('/api/donate/checkout', $input)->assertNotFound();
        $this->postJson('/api/donate/checkout', ['test' => true] + $input)->assertNotFound();
        $this->actingAs($admin)->postJson('/api/donate/checkout', $input)->assertUnprocessable();
        $this->assertDatabaseCount('donation_orders', 0);
    }

    public function test_admin_preview_and_encrypted_secrets(): void
    {
        $admin = $this->configure();
        $this->actingAs($admin)->getJson('/api/donate')->assertOk()->assertJsonPath('preview', true);
        $this->getJson('/api/admin/donate')->assertOk()->assertJsonMissing(['password1' => 'live-one'])->assertJsonPath('settings.password1_configured', true);
        $this->assertNotSame('live-one', SiteSetting::where('key', 'donation_password1')->value('value'));
        $this->getJson('/api/donate/documents/seller')->assertOk()->assertJsonPath('sections.0.title', 'Исполнитель');
    }

    public function test_incomplete_settings_cannot_enable_real_sales(): void
    {
        $admin = User::factory()->create(['role' => 'admin']);
        $this->actingAs($admin)->putJson('/api/admin/donate', ['enabled' => true])->assertUnprocessable();
        $this->assertFalse(app(DonationSettings::class)->get()['enabled']);
    }

    public function test_separate_consent_and_offer_are_required(): void
    {
        $admin = $this->configure();
        $this->actingAs($admin)->postJson('/api/donate/checkout', ['rank' => 'vip', 'email' => 'test@example.com', 'test' => true, 'accept_offer' => true])->assertUnprocessable();
        $this->assertDatabaseCount('donation_orders', 0);
    }

    public function test_test_payment_is_signed_does_not_grant_and_unlocks_launch_checklist(): void
    {
        $admin = $this->configure();
        $order = $this->checkout($admin);
        $before = MinecraftGrant::count();
        $payload = $this->paymentCallback($order, 'test-two');
        $this->postJson('/api/donate/robokassa/result', $payload)->assertOk()->assertSeeText('OK'.$order['fields']['InvId']);
        $this->assertDatabaseHas('donation_orders', ['status' => 'test_paid', 'is_test' => true]);
        $this->assertSame($before, MinecraftGrant::count());
        $this->putJson('/api/admin/donate', ['enabled' => true])->assertOk()->assertJsonPath('settings.enabled', true);
    }

    public function test_signature_amount_and_unknown_custom_parameters_cannot_forge_payment(): void
    {
        $admin = $this->configure();
        $order = $this->checkout($admin);
        $this->postJson('/api/donate/robokassa/result', $this->paymentCallback($order, 'wrong'))->assertBadRequest();
        $this->postJson('/api/donate/robokassa/result', $this->paymentCallback($order, 'test-two', '1.00'))->assertBadRequest();
        $this->postJson('/api/donate/robokassa/result', $this->paymentCallback($order, 'test-two') + ['Shp_extra' => 'bad'])->assertBadRequest();
        $this->assertDatabaseHas('donation_orders', ['status' => 'pending']);
    }

    public function test_real_payment_is_idempotent_and_still_delivers_after_shop_closes(): void
    {
        $this->freezeTime();
        $admin = $this->configure();
        $test = $this->checkout($admin);
        $this->postJson('/api/donate/robokassa/result', $this->paymentCallback($test, 'test-two'))->assertOk();
        app(DonationSettings::class)->save(['enabled' => true]);
        $user = User::factory()->create(['minecraft_username' => 'BuyerOne']);
        $order = $this->checkout($user, false);
        $before = MinecraftGrant::count();
        app(DonationSettings::class)->save(['enabled' => false]);
        $payload = $this->paymentCallback($order, 'live-two');
        $this->postJson('/api/donate/robokassa/result', $payload)->assertOk();
        $count = MinecraftGrant::count();
        $this->assertGreaterThan($before, $count);
        $this->postJson('/api/donate/robokassa/result', $payload)->assertOk();
        $this->assertSame($count, MinecraftGrant::count());
        $this->assertDatabaseHas('server_rank_grants', ['user_id' => $user->id, 'rank' => 'vip', 'source' => 'donation']);
        $this->assertDatabaseHas('donation_orders', ['status' => 'fulfilled']);
    }

    public function test_order_history_is_private(): void
    {
        $admin = $this->configure();
        $this->checkout($admin);
        $this->actingAs(User::factory()->create())->getJson('/api/donate/orders')->assertOk()->assertJsonCount(0, 'orders');
    }

    public function test_regular_users_cannot_send_test_orders_after_launch(): void
    {
        $admin = $this->configure();
        $test = $this->checkout($admin);
        $this->postJson('/api/donate/robokassa/result', $this->paymentCallback($test, 'test-two'))->assertOk();
        app(DonationSettings::class)->save(['enabled' => true]);
        $user = User::factory()->create(['minecraft_username' => 'BuyerTwo']);
        $this->actingAs($user)->postJson('/api/donate/checkout', ['rank' => 'vip', 'email' => 'buyer@example.com', 'test' => true, 'accept_offer' => true, 'accept_data' => true])->assertForbidden();
    }

    public function test_repeated_purchase_extends_the_existing_expiry(): void
    {
        $this->freezeTime();
        $admin = $this->configure();
        $test = $this->checkout($admin);
        $this->postJson('/api/donate/robokassa/result', $this->paymentCallback($test, 'test-two'))->assertOk();
        app(DonationSettings::class)->save(['enabled' => true]);
        $user = User::factory()->create(['minecraft_username' => 'RenewOne']);
        app(ServerRankService::class)->grant($user, 'vip', 15);
        $order = $this->checkout($user, false);
        $this->postJson('/api/donate/robokassa/result', $this->paymentCallback($order, 'live-two'))->assertOk();
        $this->assertSame(now()->addDays(45)->toDateTimeString(), DB::table('server_rank_grants')->where('user_id', $user->id)->where('rank', 'vip')->value('expires_at'));
    }

    public function test_descriptions_and_term_are_preserved_in_the_paid_order(): void
    {
        $this->freezeTime();
        $admin = $this->configure();
        $this->actingAs($admin)->putJson('/api/admin/donate', ['descriptions' => ['vip' => "Полёт в лобби\nНовый префикс"]])->assertOk();
        $this->getJson('/api/donate')->assertJsonPath('products.0.perks.1', 'Новый префикс')->assertJsonPath('products.0.terms.3.amount', 125000);
        foreach ($this->getJson('/api/donate')->json('products') as $product) {
            foreach ($product['terms'] as $term) {
                $this->assertSame(0, $term['amount'] % 500);
                $this->assertSame(0, ($term['original'] ?? 0) % 500);
            }
        }
        $this->putJson('/api/admin/donate', ['descriptions' => ['unknown' => 'bad']])->assertUnprocessable();
        $this->postJson('/api/donate/robokassa/result', $this->paymentCallback($this->checkout($admin), 'test-two'))->assertOk();
        app(DonationSettings::class)->save(['enabled' => true]);
        $user = User::factory()->create(['minecraft_username' => 'TermBuyer']);
        $input = ['rank' => 'vip', 'days' => 90, 'email' => 'a@example.org', 'accept_offer' => true, 'accept_data' => true];
        $this->actingAs($user)->postJson('/api/donate/checkout', ['days' => 1] + $input)->assertUnprocessable();
        $this->postJson('/api/donate/checkout', ['expected_amount' => 40230] + $input)->assertStatus(409);
        $checkout = $this->postJson('/api/donate/checkout', ['amount' => 1] + $input)->assertCreated()->assertJsonPath('fields.OutSum', '400.00')->json();
        $this->assertStringContainsString('90 дней', rawurldecode($checkout['fields']['Receipt']));
        $this->postJson('/api/donate/robokassa/result', $this->paymentCallback($checkout, 'live-two', '400.00'))->assertOk();
        $this->assertSame(now()->addDays(90)->toDateTimeString(), DB::table('server_rank_grants')->where('user_id', $user->id)->value('expires_at'));
    }

    public function test_discount_settings_and_permanent_upgrade(): void
    {
        $admin = $this->configure();
        $this->actingAs($admin)->putJson('/api/admin/donate', ['discounts' => [90 => 20, 180 => 10, 360 => 30]])->assertUnprocessable();
        $this->putJson('/api/admin/donate', ['discounts' => [90 => 10, 180 => 20, 360 => 100]])->assertUnprocessable();
        $prices = app(DonationSettings::class)->get()['permanent_prices'];
        $prices['vip'] = 250000;
        $this->putJson('/api/admin/donate', ['discounts' => [90 => 15, 180 => 25, 360 => 35], 'permanent_prices' => $prices])->assertOk();
        $this->getJson('/api/donate')->assertJsonPath('products.0.terms.1.amount', 38000)->assertJsonPath('products.0.terms.4.amount', 250000);
        $this->postJson('/api/donate/robokassa/result', $this->paymentCallback($this->checkout($admin), 'test-two'))->assertOk();
        app(DonationSettings::class)->save(['enabled' => true]);
        $user = User::factory()->create(['minecraft_username' => 'ForeverOne']);
        app(ServerRankService::class)->grant($user, 'vip', 15);
        $input = ['rank' => 'vip', 'days' => 0, 'email' => 'a@example.org', 'accept_offer' => true, 'accept_data' => true];
        $order = $this->actingAs($user)->postJson('/api/donate/checkout', $input)->assertCreated()->assertJsonPath('fields.OutSum', '2500.00')->json();
        $this->assertStringContainsString('навсегда', rawurldecode($order['fields']['Receipt']));
        $this->postJson('/api/donate/robokassa/result', $this->paymentCallback($order, 'live-two', '2500.00'))->assertOk();
        $this->assertDatabaseHas('server_rank_grants', ['user_id' => $user->id, 'rank' => 'vip', 'expires_at' => null]);
        $this->postJson('/api/donate/checkout', $input)->assertUnprocessable();
    }

    public function test_permanent_status_cannot_be_bought_again(): void
    {
        $admin = $this->configure();
        app(ServerRankService::class)->grant($admin, 'vip', null);
        $this->actingAs($admin)->postJson('/api/donate/checkout', ['rank' => 'vip', 'email' => 'buyer@example.com', 'test' => true, 'accept_offer' => true, 'accept_data' => true])->assertUnprocessable();
    }

    public function test_financial_settings_require_separate_staff_permission(): void
    {
        $owner = $this->configure();
        config(['dot_inbox.owner_id' => $owner->id]);
        $this->actingAs($owner)->getJson('/api/admin/donate')->assertOk();
        $member = User::factory()->create(['role' => 'admin']);
        $this->actingAs($member)->getJson('/api/admin/donate')->assertForbidden();
        DB::table('staff_permissions')->insert(['user_id' => $member->id, 'permission' => 'donate']);
        $this->getJson('/api/admin/donate')->assertOk();
    }
}
