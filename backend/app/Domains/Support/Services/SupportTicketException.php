<?php

namespace App\Domains\Support\Services;

use Symfony\Component\HttpKernel\Exception\HttpException;

final class SupportTicketException extends HttpException
{
    public function __construct(int $status, public readonly string $errorCode, string $message)
    {
        parent::__construct($status, $message);
    }
}
