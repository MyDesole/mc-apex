<?php

namespace App\Domains\Discord\Services;

use App\Domains\Moderation\Services\PunishmentException;
use App\Domains\Support\Services\SupportTicketException;
use Illuminate\Http\Exceptions\HttpResponseException;
use Illuminate\Http\JsonResponse;
use Illuminate\Validation\ValidationException;
use Symfony\Component\HttpKernel\Exception\HttpExceptionInterface;
use Throwable;

final class DiscordResponse
{
    public static function error(int $status, string $code, string $message, array $headers = []): JsonResponse
    {
        return response()->json(['error' => ['code' => $code, 'message' => $message]], $status, $headers);
    }

    public static function exception(Throwable $error): JsonResponse
    {
        if ($error instanceof HttpResponseException && $error->getResponse() instanceof JsonResponse) {
            return $error->getResponse();
        }

        if ($error instanceof SupportTicketException || $error instanceof PunishmentException) {
            return self::error($error->getStatusCode(), $error->errorCode, $error->getMessage(), $error->getHeaders());
        }

        if ($error instanceof ValidationException) {
            return self::error(400, 'validation', 'Проверьте поля запроса.');
        }

        $status = $error instanceof HttpExceptionInterface ? $error->getStatusCode() : 503;

        return match ($status) {
            400 => self::error(400, 'validation', 'Некорректный запрос.'),
            401, 403 => self::error(403, 'forbidden', 'Доступ запрещён.'),
            404, 405 => self::error($status, 'not_found', 'Запрашиваемый ресурс не найден.'),
            409 => self::error(409, 'conflict', $error->getMessage() ?: 'Операция конфликтует с текущим состоянием.'),
            429 => self::error(429, 'rate_limited', 'Слишком много запросов. Попробуйте позже.', $error->getHeaders()),
            default => self::error(503, 'unavailable', 'Сервис временно недоступен.'),
        };
    }
}
