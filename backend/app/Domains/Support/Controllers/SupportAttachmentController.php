<?php

namespace App\Domains\Support\Controllers;

use App\Domains\Support\Models\SupportMessage;
use Illuminate\Support\Facades\Storage;
use Symfony\Component\HttpFoundation\StreamedResponse;

final class SupportAttachmentController
{
    public function __invoke(SupportMessage $message, int $index): StreamedResponse
    {
        $attachment = $message->attachments[$index] ?? null;
        $disk = Storage::disk('local');

        abort_unless($attachment && $disk->exists($attachment['path']), 404);

        return $disk->download($attachment['path'], $attachment['name'], [
            'Content-Type' => 'application/octet-stream',
            'X-Content-Type-Options' => 'nosniff',
            'Cache-Control' => 'private, no-store',
        ]);
    }
}
