<?php

namespace App\Domains\Moderation\Services;

use Symfony\Component\HttpKernel\Exception\HttpException;

final class PunishmentException extends HttpException
{
    public function __construct(int $status, public readonly string $errorCode, string $message, array $headers = [])
    {
        parent::__construct($status, $message, headers: $headers);
    }
}
