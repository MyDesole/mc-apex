<?php

namespace App\Domains\Minecraft\Services;

use App\Domains\Users\Models\User;
use Illuminate\Support\Facades\Cache;

final class MinecraftBrowserLogin
{
    public const TTL_SECONDS = 300;

    public function __construct(private readonly MinecraftLinkService $links) {}

    public function start(string $nickname, string $uuid, string $ip): array
    {
        $user = $this->links->userByNickname($nickname);
        abort_unless($user && ! $user->isBanned(), 403, 'Вход для этого аккаунта недоступен.');
        $token = bin2hex(random_bytes(32));
        $poll = bin2hex(random_bytes(32));
        $hash = hash('sha256', $token);
        $record = [
            'user_id' => $user->id, 'nickname' => $user->minecraft_username,
            'uuid' => $uuid, 'ip' => $ip, 'code' => (string) random_int(100000, 999999),
            'revision' => $this->links->authRevision($user),
            'expires' => now()->timestamp + self::TTL_SECONDS,
            'approved' => false, 'consumed' => false, 'cancelled' => false,
        ];
        Cache::put('mc:browser:'.$hash, $record, self::TTL_SECONDS);
        Cache::put('mc:browser-poll:'.hash('sha256', $poll), $hash, self::TTL_SECONDS);

        return [
            'url' => rtrim(config('app.url'), '/').'/minecraft-login#'.$token,
            'poll_token' => $poll, 'code' => $record['code'], 'expires_in' => self::TTL_SECONDS,
        ];
    }

    public function inspect(User $user, string $token): array
    {
        $record = $this->record(hash('sha256', $token));
        $this->authorize($user, $record);

        return [
            'nickname' => $record['nickname'], 'ip' => $record['ip'], 'code' => $record['code'],
            'expires_at' => date(DATE_ATOM, $record['expires']), 'approved' => $record['approved'],
        ];
    }

    public function approve(User $user, string $token, string $code): array
    {
        $hash = hash('sha256', $token);

        return Cache::lock('mc:browser-lock:'.$hash, 5)->block(2, function () use ($user, $hash, $code): array {
            $record = $this->record($hash);
            $this->authorize($user, $record);
            abort_unless(hash_equals($record['code'], $code), 422, 'Код не совпадает. Сверьте его с Minecraft.');
            $record['approved'] = true;
            $this->save($hash, $record);

            return ['ok' => true];
        });
    }

    public function poll(string $pollToken, bool $cancel = false): array
    {
        $hash = Cache::get('mc:browser-poll:'.hash('sha256', $pollToken));
        if (! is_string($hash)) {
            return ['status' => 'expired'];
        }

        return Cache::lock('mc:browser-lock:'.$hash, 5)->block(2, function () use ($hash, $cancel): array {
            $record = Cache::get('mc:browser:'.$hash);
            if (! is_array($record) || $record['expires'] <= now()->timestamp || $record['cancelled'] || $record['consumed']) {
                return ['status' => 'expired'];
            }
            if ($cancel) {
                $record['cancelled'] = true;
                $this->save($hash, $record);

                return ['status' => 'cancelled'];
            }
            $user = User::find($record['user_id']);
            if (! $user || ! $this->current($user, $record)) {
                return ['status' => 'expired'];
            }
            if (! $record['approved']) {
                return ['status' => 'pending'];
            }
            $user = $this->links->rememberAuthenticatedUuid($user, $record['uuid']);
            if (! $user) {
                return ['status' => 'expired'];
            }

            $record['consumed'] = true;
            $this->save($hash, $record);

            return ['status' => 'approved', 'player' => $this->links->profilePayload($user)];
        });
    }

    private function record(string $hash): array
    {
        $record = Cache::get('mc:browser:'.$hash);
        abort_unless(is_array($record) && $record['expires'] > now()->timestamp && ! $record['cancelled'] && ! $record['consumed'], 410, 'Ссылка истекла или уже использована. Зайдите на сервер ещё раз.');

        return $record;
    }

    private function authorize(User $user, array $record): void
    {
        abort_unless((int) $record['user_id'] === (int) $user->id, 403, 'Этот вход относится к другому аккаунту. Войдите в аккаунт с привязанным Minecraft-ником.');
        abort_unless($this->current($user, $record), 410, 'Данные аккаунта изменились. Зайдите на сервер ещё раз.');
    }

    private function current(User $user, array $record): bool
    {
        return ! $user->isBanned() && $user->minecraft_username === $record['nickname']
            && hash_equals($record['revision'], $this->links->authRevision($user));
    }

    private function save(string $hash, array $record): void
    {
        Cache::put('mc:browser:'.$hash, $record, max(1, $record['expires'] - now()->timestamp));
    }
}
