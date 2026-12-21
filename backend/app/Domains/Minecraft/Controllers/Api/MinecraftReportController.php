<?php

namespace App\Domains\Minecraft\Controllers\Api;

use App\Domains\Moderation\Models\Report;
use App\Domains\Moderation\Services\ReportService;
use App\Domains\Users\Models\User;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;
use Illuminate\Http\Request;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\Rule;

class MinecraftReportController extends Controller
{
    public const REASONS = [
        'cheating' => 'Подозрение на читы',
        'killaura' => 'KillAura / AimAssist',
        'reach' => 'Reach',
        'autoclicker' => 'AutoClicker',
        'fly' => 'Fly / Speed',
        'antikb' => 'AntiKnockback',
        'insult' => 'Оскорбления',
        'other' => 'Другое',
    ];

    public function store(Request $request): JsonResponse
    {
        $data = $request->validate([
            'reporter' => ['required', 'string', 'regex:/\A[A-Za-z0-9_]{3,16}\z/'],
            'target' => ['required', 'string', 'regex:/\A[A-Za-z0-9_]{3,16}\z/'],
            'reason' => ['required', Rule::in(array_keys(self::REASONS))],
            'comment' => ['nullable', 'string', 'max:500'],
            'world' => ['required', 'string', 'max:100', 'regex:/\A[A-Za-z0-9_.\-]+\z/'],
            'x' => ['required', 'numeric', 'between:-30000000,30000000'],
            'y' => ['required', 'numeric', 'between:-2048,2048'],
            'z' => ['required', 'numeric', 'between:-30000000,30000000'],
        ]);
        [$report, $created] = DB::transaction(function () use ($data) {
            // Serialize submissions by the reporter across commands and concurrent HTTP requests.
            $reporter = User::whereRaw('LOWER(minecraft_username) = ?', [strtolower($data['reporter'])])->lockForUpdate()->firstOrFail();
            abort_if($reporter->is_banned, 403, 'Аккаунт заблокирован.');
            $target = User::whereRaw('LOWER(minecraft_username) = ?', [strtolower($data['target'])])->firstOrFail();
            abort_if($reporter->id === $target->id, 422, 'Нельзя пожаловаться на себя.');
            // Retries do not create new reports or repeat staff notifications.
            $existing = Report::where('reporter_id', $reporter->id)->where('subject_type', 'user')
                ->where('subject_id', $target->id)->where('status', Report::STATUS_OPEN)->first();
            if ($existing) {
                return [$existing, false];
            }
            abort_if(Report::where('reporter_id', $reporter->id)->where('created_at', '>', now()->subMinute())->exists(),
                429, 'Отправлять жалобу можно раз в минуту.', ['Retry-After' => '60']);
            $reason = in_array($data['reason'], ['insult', 'other'], true) ? $data['reason'] : 'cheating';
            $comment = self::REASONS[$data['reason']].(empty($data['comment']) ? '' : ': '.trim($data['comment']));
            $report = app(ReportService::class)->submit($reporter, 'user', $target->id, $reason, $comment);
            $position = implode(', ', array_map(fn ($key) => round((float) $data[$key], 1), ['x', 'y', 'z']));
            $report->update(['snapshot' => "[Minecraft] {$data['reporter']} → {$data['target']}\nПричина: ".self::REASONS[$data['reason']]
                ."\nМир: {$data['world']}\nПозиция нарушителя: {$position}\nВремя UTC: ".now()->utc()->toIso8601String()]);

            return [$report, true];
        });

        return response()->json(['report' => ['id' => $report->id, 'status' => $report->status], 'created' => $created], $created ? 201 : 200);
    }
}
