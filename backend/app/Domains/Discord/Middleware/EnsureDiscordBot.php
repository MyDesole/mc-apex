<?php

namespace App\Domains\Discord\Middleware;

use Closure;
use Illuminate\Http\Request;
use Symfony\Component\HttpFoundation\Response;

final class EnsureDiscordBot
{
    public function handle(Request $request, Closure $next): Response
    {
        $key = (string) config('services.discord.bot_key');

        if (trim($key) === '' || ! hash_equals($key, (string) $request->header('X-Discord-Bot-Key'))) {
            return response()->json(['error' => ['code' => 'forbidden', 'message' => 'Доступ запрещён.']], 403);
        }

        return $next($request);
    }
}
