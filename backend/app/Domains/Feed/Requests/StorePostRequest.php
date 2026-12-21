<?php

namespace App\Domains\Feed\Requests;

use App\Http\Requests\BaseFormRequest;

class StorePostRequest extends BaseFormRequest
{
    public function rules(): array
    {
        return [
            'body' => ['nullable', 'string', 'max:5000', 'required_without_all:attachment,original_post_id'],
            'clan_id' => ['nullable', 'integer', 'exists:clans,id'],
            'original_post_id' => ['nullable', 'integer', 'exists:feed_posts,id'],
            'attachment' => ['nullable', 'file', 'max:20480', 'prohibits:original_post_id',
                'mimetypes:image/jpeg,image/png,image/webp,image/gif,video/mp4,application/mp4,video/webm,application/pdf,text/plain,application/zip,application/x-zip-compressed'],
        ];
    }
}
