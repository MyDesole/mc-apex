<?php

namespace App\Domains\Core\Requests\Admin;

use App\Http\Requests\BaseFormRequest;

class UpdateSiteSettingsRequest extends BaseFormRequest
{
    public function rules(): array
    {
        return [
            'quick_actions' => ['sometimes', 'array:quick_event_enabled,quick_event_title,quick_event_path,quick_event_description'],
            'quick_actions.quick_event_enabled' => ['required_with:quick_actions', 'boolean'],
            'quick_actions.quick_event_title' => ['required_with:quick_actions', 'string', 'max:60'],
            'quick_actions.quick_event_description' => ['nullable', 'string', 'max:160'],
            'quick_actions.quick_event_path' => ['required_with:quick_actions', 'string', 'max:250', function ($attribute, $value, $fail) {
                if (! str_starts_with($value, '/') || str_starts_with($value, '//')
                    || preg_match('/[\\\\\\s\\x00-\\x1F\\x7F]/u', $value)) {
                    $fail('Укажите путь на сайте, например /winter.');
                }
            }],
            'hero' => ['nullable', 'array'],
            'socials' => ['nullable', 'array'],
            'footer' => ['nullable', 'array'],
            'stats' => ['nullable', 'array'],
            // Очки общего рейтинга: только известные ключи и целые числа
            'rating' => ['nullable', 'array:rating_match_win,rating_war_participation,rating_war_win'],
            'rating.*' => ['integer', 'min:0', 'max:1000'],
        ];
    }
}
