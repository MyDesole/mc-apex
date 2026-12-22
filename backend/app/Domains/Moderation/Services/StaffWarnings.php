<?php

namespace App\Domains\Moderation\Services;

use App\Domains\Discord\Services\DiscordEvents;
use App\Domains\Moderation\Models\ModerationLog;
use App\Domains\Users\Models\User;
use Illuminate\Support\Carbon;
use Illuminate\Support\Facades\DB;

final class StaffWarnings
{
    public function __construct(private readonly PunishmentService $punishments, private readonly DiscordEvents $events) {}

    public function listing(User $target): array
    {
        $warnings = DB::table('staff_warnings')->where('target_id', $target->id)->orderBy('id')->get();
        $actors = User::whereIn('id', $warnings->pluck('issued_by_id')->merge($warnings->pluck('revoked_by_id'))->filter()->unique())->get()->keyBy('id');

        return [
            'warns' => $warnings->map(fn (object $warning) => $this->present($warning, $target,
                $actors->get($warning->issued_by_id), $actors->get($warning->revoked_by_id)))->all(),
            'active_count' => $warnings->whereNull('revoked_at')->count(),
        ];
    }

    public function issue(User $actor, User $target, string $reason): array
    {
        $this->punishments->moderator($actor, adminOnly: true);

        return DB::transaction(function () use ($actor, $target, $reason): array {
            $target = User::query()->lockForUpdate()->findOrFail($target->id);
            if ($target->role === 'user') {
                throw new PunishmentException(400, 'validation', 'Предупреждение можно выдать только сотруднику.');
            }

            $id = DB::table('staff_warnings')->insertGetId([
                'target_id' => $target->id, 'issued_by_id' => $actor->id, 'reason' => $reason, 'created_at' => now(),
            ]);

            return $this->changed($id, $target, $actor, 'staff.warned', $reason);
        }, attempts: 3);
    }

    public function revoke(User $actor, int $id, string $reason): array
    {
        $this->punishments->moderator($actor, adminOnly: true);

        return DB::transaction(function () use ($actor, $id, $reason): array {
            $warning = DB::table('staff_warnings')->find($id);
            $target = $warning ? User::query()->lockForUpdate()->find($warning->target_id) : null;
            if (! $target) {
                throw new PunishmentException(404, 'not_found', 'Предупреждение не найдено.');
            }

            $updated = DB::table('staff_warnings')->where('id', $id)->whereNull('revoked_at')->update([
                'revoked_at' => now(), 'revoked_by_id' => $actor->id, 'revoke_reason' => $reason,
            ]);
            if (! $updated) {
                throw new PunishmentException(409, 'conflict', 'Предупреждение уже отозвано.');
            }

            return $this->changed($id, $target, $actor, 'staff.warn_revoked', $reason);
        }, attempts: 3);
    }

    private function changed(int $id, User $target, User $actor, string $event, string $reason): array
    {
        $row = DB::table('staff_warnings')->find($id);
        $data = [
            'warn' => $this->present($row, $target, User::find($row->issued_by_id), $row->revoked_at ? $actor : null),
            'active_count' => DB::table('staff_warnings')->where('target_id', $target->id)->whereNull('revoked_at')->count(),
        ];
        $this->events->record($event, $data);
        ModerationLog::record($actor, $event, $target->id, ['source' => 'discord', 'reason' => $reason], 'staff_warn', $id);

        return $data;
    }

    private function present(object $row, User $target, ?User $issuer, ?User $revoker): array
    {
        return [
            'id' => $row->id, 'status' => $row->revoked_at ? 'revoked' : 'active', 'reason' => $row->reason,
            'created_at' => Carbon::parse($row->created_at)->toIso8601ZuluString(),
            'target' => $this->punishments->identity($target) + ['role' => $target->role],
            'issued_by' => $this->punishments->identity($issuer),
            'revoked_at' => $row->revoked_at ? Carbon::parse($row->revoked_at)->toIso8601ZuluString() : null,
            'revoked_by' => $row->revoked_at ? $this->punishments->identity($revoker) : null,
        ];
    }
}
