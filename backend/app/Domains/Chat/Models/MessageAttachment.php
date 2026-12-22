<?php

namespace App\Domains\Chat\Models;

use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;
use Illuminate\Support\Facades\Storage;

class MessageAttachment extends Model
{
    protected $fillable = [
        'message_id', 'user_id', 'original_name', 'path', 'mime', 'size', 'is_image', 'is_voice', 'duration',
    ];

    protected $casts = [
        'is_image' => 'boolean',
        'is_voice' => 'boolean',
        'duration' => 'integer',
        'size' => 'integer',
    ];

    protected $appends = ['url', 'human_size'];

    public function message(): BelongsTo
    {
        return $this->belongsTo(Message::class);
    }

    public function storageDisk(): string
    {
        if (str_starts_with($this->path, 'chat/') && ! Storage::disk('local')->exists($this->path)) {
            return 'public';
        }

        return 'local';
    }

    public function getUrlAttribute(): string
    {
        return url('/api/chat/attachments/'.$this->id.'/download');
    }

    public function getHumanSizeAttribute(): string
    {
        $bytes = (int) $this->size;

        foreach (['Б', 'КБ', 'МБ', 'ГБ'] as $index => $unit) {
            if ($bytes < 1024 || $index === 3) {
                return round($bytes, $index === 0 ? 0 : 1).' '.$unit;
            }

            $bytes /= 1024;
        }

        return $bytes.' Б';
    }
}
