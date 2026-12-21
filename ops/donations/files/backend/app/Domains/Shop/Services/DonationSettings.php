<?php

namespace App\Domains\Shop\Services;

use App\Domains\Core\Models\SiteSetting;
use App\Domains\Shop\Models\DonationOrder;
use Illuminate\Support\Facades\Crypt;
use Illuminate\Validation\ValidationException;

class DonationSettings
{
    public const SECRETS = ['password1', 'password2', 'test_password1', 'test_password2'];

    public const PRICES = ['vip' => 14900, 'mvp' => 29900, 'mvp_plus' => 44900, 'apex' => 69900, 'legend' => 99900];

    public function get(): array
    {
        $s = array_replace(['enabled' => false, 'seller_name' => '', 'seller_inn' => '', 'seller_address' => '', 'support_email' => '', 'merchant_login' => '', 'npd_confirmed' => false, 'receipts_confirmed' => false, 'provider_approved' => false, 'legal_approved' => false, 'prices' => self::PRICES], collect(SiteSetting::group('donation'))->mapWithKeys(fn ($v, $k) => [substr($k, 9) => $v])->all());
        foreach (self::SECRETS as $key) {
            $s[$key] = empty($s[$key]) ? '' : Crypt::decryptString($s[$key]);
        }

        return $s;
    }

    public function documentsReady(?array $s = null): bool
    {
        $s ??= $this->get();

        return $s['legal_approved'] && $s['npd_confirmed'] && mb_strlen(trim($s['seller_name'])) >= 5 && preg_match('/^\d{12}$/D', $s['seller_inn']) && trim($s['seller_address']) !== '' && filter_var($s['support_email'], FILTER_VALIDATE_EMAIL);
    }

    public function readiness(?array $s = null): array
    {
        $s ??= $this->get();

        return [
            ['key' => 'seller', 'label' => 'ФИО, ИНН, адрес и контакт для обращений', 'ready' => $this->documentsReady($s)],
            ['key' => 'credentials', 'label' => 'Логин Robokassa и четыре пароля', 'ready' => (bool) ($s['merchant_login'] && $s['password1'] && $s['password2'] && $s['test_password1'] && $s['test_password2'])],
            ['key' => 'receipts', 'label' => 'Робочеки СМЗ подключены в «Мой налог»', 'ready' => (bool) $s['receipts_confirmed']],
            ['key' => 'provider', 'label' => 'Магазин одобрен Robokassa', 'ready' => (bool) $s['provider_approved']],
            ['key' => 'test', 'label' => 'Получен подписанный успешный тестовый платёж', 'ready' => DonationOrder::where('is_test', true)->where('status', 'test_paid')->exists()],
        ];
    }

    public function admin(): array
    {
        $s = $this->get();
        foreach (self::SECRETS as $key) {
            $s[$key.'_configured'] = $s[$key] !== '';
            unset($s[$key]);
        }

        return ['settings' => $s, 'readiness' => $this->readiness(), 'documents_ready' => $this->documentsReady()];
    }

    public function save(array $input): array
    {
        $s = array_replace($this->get(), array_filter($input, fn ($v, $k) => ! in_array($k, self::SECRETS, true) || $v !== null && $v !== '', ARRAY_FILTER_USE_BOTH));
        if ($s['enabled'] && in_array(false, array_column($this->readiness($s), 'ready'), true)) {
            throw ValidationException::withMessages(['enabled' => 'Сначала выполните все пункты подключения.']);
        }
        foreach ($s as $key => $value) {
            SiteSetting::set('donation_'.$key, in_array($key, self::SECRETS, true) && $value !== '' ? Crypt::encryptString($value) : $value, is_bool($value) ? 'bool' : (is_array($value) ? 'json' : 'string'), 'donation');
        }

        return $this->admin();
    }
}
