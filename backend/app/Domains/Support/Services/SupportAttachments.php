<?php

namespace App\Domains\Support\Services;

use App\Domains\Support\Models\SupportMessage;
use Illuminate\Http\Client\ConnectionException;
use Illuminate\Support\Facades\Http;
use Illuminate\Support\Facades\Storage;
use Illuminate\Support\Facades\URL;
use Illuminate\Support\Str;
use Illuminate\Validation\ValidationException;

final class SupportAttachments
{
    public const MAX_FILES = 3;

    private const MAX_BYTES = 12 * 1024 * 1024;

    private const MIME_TYPES = [
        'image/jpeg', 'image/png', 'image/webp', 'image/gif',
        'video/mp4', 'video/webm', 'application/pdf', 'text/plain',
        'text/markdown', 'application/json', 'application/zip',
        'application/vnd.rar', 'application/x-rar', 'application/x-7z-compressed',
    ];

    public static function links(SupportMessage $message): array
    {
        $links = [];

        foreach ($message->attachments ?? [] as $index => $attachment) {
            $links[] = [
                'name' => $attachment['name'],
                'url' => URL::temporarySignedRoute('support.attachment', now()->addDays(14), [
                    'message' => $message->id,
                    'index' => $index,
                ]),
            ];
        }

        return $links;
    }

    public function download(array $attachments): array
    {
        $stored = [];

        try {
            foreach ($attachments as $attachment) {
                $stored[] = $this->store($attachment['name'], $attachment['url']);
            }

            return $stored;
        } catch (\Throwable $error) {
            $this->delete($stored);

            throw $error;
        }
    }

    public function delete(array $attachments): void
    {
        Storage::disk('local')->delete(array_column($attachments, 'path'));
    }

    private function store(string $name, string $url): array
    {
        $parts = parse_url($url);

        if (($parts['scheme'] ?? null) !== 'https'
            || ! in_array($parts['host'] ?? null, ['cdn.discordapp.com', 'media.discordapp.net'], true)
            || isset($parts['user']) || isset($parts['pass']) || isset($parts['fragment'])
            || ($parts['port'] ?? 443) !== 443
            || ! preg_match('~^/attachments/[0-9]+/[0-9]+/[^/]+$~D', $parts['path'] ?? '')
            || preg_match('~[/\\\\\x00-\x1f\x7f]~', $name)) {
            throw ValidationException::withMessages(['attachments' => 'Недопустимое имя файла или адрес Discord CDN.']);
        }

        try {
            $response = Http::connectTimeout(3)->timeout(8)->withOptions([
                'allow_redirects' => false,
                'stream' => true,
                'read_timeout' => 3,
            ])->get($url);
        } catch (ConnectionException) {
            throw ValidationException::withMessages(['attachments' => 'Не удалось скачать вложение Discord.']);
        }

        $body = $response->toPsrResponse()->getBody();
        $file = tmpfile();

        if ($file === false) {
            $body->close();

            throw new \RuntimeException('Support attachment temporary file is unavailable.');
        }

        try {
            if (! $response->successful() || (int) $response->header('Content-Length') > self::MAX_BYTES) {
                throw ValidationException::withMessages(['attachments' => 'Вложение недоступно или больше 12 МБ.']);
            }

            $size = 0;
            $deadline = microtime(true) + 8;

            while (! $body->eof()) {
                try {
                    $chunk = $body->read(65536);
                } catch (\RuntimeException) {
                    throw ValidationException::withMessages(['attachments' => 'Не удалось скачать вложение Discord.']);
                }
                $size += strlen($chunk);

                if ($size > self::MAX_BYTES || microtime(true) > $deadline || ($chunk === '' && ! $body->eof())) {
                    throw ValidationException::withMessages(['attachments' => 'Вложение недоступно или больше 12 МБ.']);
                }
                if (fwrite($file, $chunk) !== strlen($chunk)) {
                    throw new \RuntimeException('Support attachment could not be written.');
                }
            }

            $mime = (new \finfo(FILEINFO_MIME_TYPE))->file(stream_get_meta_data($file)['uri']);

            if (! in_array($mime, self::MIME_TYPES, true)) {
                throw ValidationException::withMessages(['attachments' => 'Тип вложения не поддерживается.']);
            }

            rewind($file);
            $path = 'support/'.Str::uuid();

            if (! Storage::disk('local')->put($path, $file)) {
                throw new \RuntimeException('Support attachment could not be stored.');
            }

            return ['name' => $name, 'path' => $path];
        } finally {
            $body->close();
            fclose($file);
        }
    }
}
