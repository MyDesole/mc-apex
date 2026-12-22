<?php

namespace App\Domains\Discord\Middleware;

use App\Domains\Discord\Services\DiscordResponse;
use App\Domains\Moderation\Models\ScreenshareCheck;
use App\Domains\Moderation\Services\PunishmentException;
use App\Domains\Moderation\Services\ScreenshareService;
use Closure;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\Crypt;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Str;
use Illuminate\Validation\ValidationException;
use Symfony\Component\HttpFoundation\Response;
use Symfony\Component\HttpKernel\Exception\ServiceUnavailableHttpException;

final class DiscordIdempotency
{
    public function handle(Request $request, Closure $next): Response
    {
        if ($request->isMethodSafe()) {
            return $next($request);
        }

        if (str_contains($request->path(), '/screenshares/')) {
            app(ScreenshareService::class)->purge();
        }

        $key = strtolower((string) $request->header('Idempotency-Key'));

        if (! Str::isUuid($key)) {
            return DiscordResponse::error(400, 'validation', 'Укажите UUID в заголовке Idempotency-Key.');
        }

        $input = $request->all();
        ksort($input);
        $identity = [$request->method(), $request->path(), $input];
        if ($request->routeIs('site.punishments.*')) {
            $identity[] = $request->user()?->id;
        }
        $fingerprint = hash('sha256', serialize($identity));

        return DB::transaction(function () use ($key, $fingerprint, $request, $next): Response {
            DB::table('discord_idempotency')->where('key', $key)->where('expires_at', '<=', now())->delete();
            DB::table('discord_idempotency')->insertOrIgnore([
                'key' => $key,
                'fingerprint' => $fingerprint,
                'expires_at' => now()->addDay(),
            ]);
            $entry = DB::table('discord_idempotency')->where('key', $key)->lockForUpdate()->first();

            if ($entry->fingerprint !== $fingerprint) {
                return DiscordResponse::error(409, 'conflict', 'Этот ключ повтора уже использован для другого запроса.');
            }

            if ($entry->status !== null) {
                $response = JsonResponse::fromJsonString(Crypt::decryptString($entry->response), $entry->status);
                $response->headers->add(json_decode($entry->headers ?? '{}', true));

                return $response;
            }

            try {
                $response = $next($request);
            } catch (ValidationException|PunishmentException $error) {
                $response = DiscordResponse::exception($error);
            }

            if (! $response instanceof JsonResponse || $response->getStatusCode() >= 500) {
                throw new ServiceUnavailableHttpException;
            }

            DB::table('discord_idempotency')->where('key', $key)->update([
                'status' => $response->getStatusCode(),
                'response' => Crypt::encryptString($response->getContent()),
                'headers' => json_encode(array_intersect_key($response->headers->all(), ['retry-after' => true]), JSON_THROW_ON_ERROR),
                'screenshare_check_id' => $request->route('check') instanceof ScreenshareCheck ? $request->route('check')->id : null,
                'expires_at' => now()->addDay(),
            ]);

            return $response;
        }, attempts: 3);
    }
}
