<?php

namespace App\Domains\Support\Models;

use App\Domains\Users\Models\User;
use Illuminate\Database\Eloquent\Model;
use Illuminate\Database\Eloquent\Relations\BelongsTo;
use Illuminate\Database\Eloquent\Relations\HasMany;

/**
 * Обращение в техподдержку.
 *
 * open — ждёт ответа персонала, answered — персонал ответил и ждёт игрока,
 * closed — вопрос решён (игрок может написать снова, и тикет откроется).
 */
class SupportTicket extends Model
{
    public const STATUS_OPEN = 'open';

    public const STATUS_ANSWERED = 'answered';

    public const STATUS_CLOSED = 'closed';

    public const CATEGORIES = [
        'account' => 'Аккаунт и вход',
        'tier_test' => 'Тир-тесты',
        'shop' => 'Магазин и ApexCoin',
        'clan' => 'Кланы',
        'report' => 'Жалоба на игрока',
        'appeal' => 'Апелляция',
        'ss_appeal' => 'Апелляция проверки',
        'staff_apply' => 'Заявка в персонал',
        'media_apply' => 'Заявка на медиа',
        'bug' => 'Ошибка на сайте',
        'other' => 'Другое',
    ];

    protected $attributes = ['source' => 'site'];

    protected $fillable = ['user_id', 'subject', 'category', 'status', 'assigned_to', 'last_message_at', 'source'];

    public const CATEGORY_DESCRIPTIONS = [
        'account' => 'Профиль, привязки и доступ к аккаунту',
        'tier_test' => 'Запись, прохождение и результаты тестирования',
        'shop' => 'Покупки, платежи и баланс',
        'clan' => 'Управление кланом и его участниками',
        'report' => 'Нарушение правил: ник, время и доказательства',
        'appeal' => 'Обжалование мута или бана',
        'ss_appeal' => 'Обжалование итога проверки на читы',
        'staff_apply' => 'Хелпер или проверяющий',
        'media_apply' => 'Медиа-статус для автора контента',
        'bug' => 'Проблемы и сбои на сайте',
        'other' => 'Остальные вопросы к команде проекта',
    ];

    protected $casts = [
        'last_message_at' => 'datetime',
        'rating' => 'integer',
    ];

    public function user(): BelongsTo
    {
        return $this->belongsTo(User::class);
    }

    public function assignee(): BelongsTo
    {
        return $this->belongsTo(User::class, 'assigned_to');
    }

    public function messages(): HasMany
    {
        return $this->hasMany(SupportMessage::class, 'ticket_id');
    }
}
