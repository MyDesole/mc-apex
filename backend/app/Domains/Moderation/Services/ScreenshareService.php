<?php

namespace App\Domains\Moderation\Services;

use App\Domains\Discord\Services\DiscordEvents;
use App\Domains\Moderation\Models\Punishment;
use App\Domains\Moderation\Models\ScreenshareCheck;
use App\Domains\Users\Models\User;
use Carbon\CarbonImmutable;
use Illuminate\Support\Facades\Crypt;
use Illuminate\Support\Facades\DB;

final class ScreenshareService
{
    public function __construct(private readonly DiscordEvents $events, private readonly PunishmentService $punishments) {}

    public function authorize(User $actor): void
    {
        $actor->refresh();
        abort_unless(in_array($actor->role, ['screensharer', 'admin'], true) && ! $actor->isBanned(), 403);
    }

    public function present(ScreenshareCheck $check): array
    {
        $check->loadMissing(['suspect', 'requester', 'checker']);

        return [
            'id' => $check->id, 'status' => $check->status, 'reason' => $check->reason,
            'created_at' => $check->created_at->toIso8601ZuluString(),
            'expires_at' => $check->expires_at?->toIso8601ZuluString(),
            'suspect' => $this->identity($check->suspect), 'requested_by' => $this->identity($check->requester),
            'checker' => $this->identity($check->checker), 'claimed_via' => $check->claimed_via,
            'claimed_at' => $check->claimed_at?->toIso8601ZuluString(),
            'suspect_online' => $check->suspect_online, 'frozen' => $check->frozen, 'code_received' => $check->code_received,
            'result' => $check->result, 'comment' => $check->comment,
            'finished_at' => $check->finished_at?->toIso8601ZuluString(), 'punishment_id' => $check->punishment_id,
        ];
    }

    public function listing(): array
    {
        $this->expire();

        return ScreenshareCheck::with(['suspect', 'requester', 'checker'])->whereIn('status', ['requested', 'claimed'])
            ->orderBy('id')->get()->map($this->present(...))->all();
    }

    public function request(User $requester, User $suspect, string $reason): ScreenshareCheck
    {
        return DB::transaction(function () use ($requester, $suspect, $reason): ScreenshareCheck {
            $this->lock();
            abort_if($requester->isBanned() || $requester->is($suspect), 403);
            $this->availableSuspect($suspect);
            $check = ScreenshareCheck::create([
                'status' => 'requested', 'suspect_id' => $suspect->id, 'requested_by_id' => $requester->id,
                'reason' => $reason, 'expires_at' => now()->addMinutes(15),
            ]);
            $this->publish('requested', $check, 'game');

            return $check;
        });
    }

    public function direct(User $actor, User $suspect, string $reason): ScreenshareCheck
    {
        return DB::transaction(function () use ($actor, $suspect, $reason): ScreenshareCheck {
            $this->lock();
            $this->authorize($actor);
            $this->availableSuspect($suspect);
            abort_if($actor->is($suspect), 403);
            $this->availableChecker($actor);
            $check = ScreenshareCheck::create([
                'status' => 'claimed', 'suspect_id' => $suspect->id, 'reason' => $reason,
                'checker_id' => $actor->id, 'claimed_via' => 'game', 'claimed_at' => now(),
            ]);
            $this->publish('claimed', $check, 'game');

            return $check;
        });
    }

    public function claim(ScreenshareCheck $check, User $actor, string $source): ScreenshareCheck
    {
        $this->expire();

        return DB::transaction(function () use ($check, $actor, $source): ScreenshareCheck {
            $this->lock();
            $this->authorize($actor);
            $check = $check->fresh();
            abort_if($actor->id === $check->suspect_id, 403);
            abort_if(! in_array($check->status, ['requested', 'claimed'], true)
                || ($source !== 'game' && $check->status !== 'requested')
                || ($source === 'game' && $check->status === 'claimed' && $check->checker_id === $actor->id && $check->claimed_via === 'game'), 409);
            $this->availableChecker($actor, $check->id);
            $check->fill([
                'status' => 'claimed', 'checker_id' => $actor->id, 'claimed_via' => $source,
                'claimed_at' => now(), 'expires_at' => null,
            ])->save();
            $check->unsetRelation('checker');
            $this->publish('claimed', $check, $source, 'start');

            return $check;
        });
    }

    public function release(ScreenshareCheck $check, User $actor, string $source): ScreenshareCheck
    {
        return DB::transaction(function () use ($check, $actor, $source): ScreenshareCheck {
            $this->lock();
            $check = $check->fresh();
            $this->assigned($check, $actor);
            $check->fill([
                'status' => 'requested', 'checker_id' => null, 'claimed_at' => null,
                'claimed_via' => null, 'expires_at' => now()->addMinutes(15),
            ])->save();
            $check->unsetRelation('checker');
            $this->publish('released', $check, $source, 'release', ['released_by' => $this->identity($actor)]);

            return $check;
        });
    }

    public function finish(ScreenshareCheck $check, User $actor, string $source, string $result, ?string $comment): ScreenshareCheck
    {
        return DB::transaction(function () use ($check, $actor, $source, $result, $comment): ScreenshareCheck {
            $this->lock();
            $check = $check->fresh();
            $this->assigned($check, $actor);
            $check->fill([
                'status' => 'finished', 'result' => $result, 'comment' => $comment,
                'finished_at' => now(), 'expires_at' => null, 'frozen' => false,
            ])->save();
            $this->publish('finished', $check, $source, 'finish', ['finished_by' => $this->identity($actor)]);

            return $check;
        });
    }

    public function status(ScreenshareCheck $check, string $change): ScreenshareCheck
    {
        return DB::transaction(function () use ($check, $change): ScreenshareCheck {
            $this->lock();
            $check = $check->fresh();
            abort_unless(in_array($check->status, ['requested', 'claimed'], true), 409);
            $fields = match ($change) {
                'waiting_match' => ['frozen' => false],
                'frozen' => ['frozen' => true],
                'suspect_left' => ['suspect_online' => false],
                'suspect_returned' => ['suspect_online' => true],
                'code_received' => ['code_received' => true],
            };
            $check->fill($fields)->save();
            $this->publish('status', $check, 'game', extra: ['change' => $change]);

            return $check;
        });
    }

    public function message(ScreenshareCheck $check, ?User $actor, string $source, string $from, string $text, ?string $discordId): array
    {
        return DB::transaction(function () use ($check, $actor, $source, $from, $text, $discordId): array {
            $this->lock();
            $check = $check->fresh();
            if ($actor) {
                $this->assigned($check, $actor);
            }
            abort_unless($check->status === 'claimed' && $check->claimed_via === 'discord', 409);
            if ($discordId !== null) {
                $existing = DB::table('screenshare_messages')->where('discord_message_id', $discordId)->first();
                if ($existing) {
                    abort_unless($existing->check_id === $check->id && $existing->source === $source && Crypt::decryptString($existing->text) === $text, 409);

                    return $this->presentMessage($existing);
                }
            }
            $id = DB::table('screenshare_messages')->insertGetId([
                'check_id' => $check->id, 'from' => $from, 'text' => Crypt::encryptString($text),
                'source' => $source, 'discord_message_id' => $discordId, 'created_at' => now(),
            ]);
            $message = $this->presentMessage(DB::table('screenshare_messages')->find($id));
            $this->events->record('screenshare.message', ['check_id' => $check->id, 'message' => $message]);
            if ($source !== 'game') {
                $this->command('message', ['check_id' => $check->id, 'text' => $text]);
            }

            return $message;
        });
    }

    public function messages(ScreenshareCheck $check, User $actor): array
    {
        $this->authorize($actor);
        abort_unless($actor->role === 'admin' || $actor->id === $check->checker_id, 403);
        if ($check->finished_at?->lte(now()->subDay())) {
            return [];
        }

        return DB::table('screenshare_messages')->where('check_id', $check->id)->orderBy('id')
            ->get()->map($this->presentMessage(...))->all();
    }

    public function attachPunishment(int $id, Punishment $punishment): void
    {
        $check = ScreenshareCheck::query()->lockForUpdate()->findOrFail($id);
        abort_unless($punishment->type === 'ban' && $check->status === 'finished'
            && in_array($check->result, ['cheats', 'refuse'], true) && $check->suspect_id === $punishment->target_id, 409);
        abort_if($check->punishment_id !== null, 409);
        $check->punishment_id = $punishment->id;
        $check->save();
    }

    public function expire(): void
    {
        DB::transaction(function (): void {
            $this->lock();
            ScreenshareCheck::where('status', 'requested')->where('expires_at', '<=', now())->orderBy('id')
                ->get()->each(function (ScreenshareCheck $check): void {
                    $check->fill(['status' => 'expired', 'finished_at' => now(), 'frozen' => false])->save();
                    $this->publish('expired', $check, 'system', 'expire');
                });
        });
    }

    public function purge(): void
    {
        ScreenshareCheck::where('finished_at', '<=', now()->subDay())->whereNull('messages_purged_at')
            ->eachById(function (ScreenshareCheck $check): void {
                DB::transaction(function () use ($check): void {
                    $check = ScreenshareCheck::query()->lockForUpdate()->findOrFail($check->id);
                    DB::table('screenshare_messages')->where('check_id', $check->id)->delete();
                    DB::table('discord_events')->where('type', 'screenshare.message')->where('payload->check_id', $check->id)->delete();
                    DB::table('minecraft_commands')->where('type', 'screenshare.message')->where('data->check_id', $check->id)->delete();
                    DB::table('discord_idempotency')->where('screenshare_check_id', $check->id)->delete();
                    $check->messages_purged_at = now();
                    $check->save();
                });
            });
    }

    private function lock(): void
    {
        DB::table('screenshare_stream')->where('id', 1)->lockForUpdate()->first();
    }

    private function availableSuspect(User $suspect): void
    {
        abort_if(in_array($suspect->role, ['admin', 'curator'], true), 403);
        abort_if(ScreenshareCheck::where('suspect_id', $suspect->id)->whereIn('status', ['requested', 'claimed'])->exists(), 409);
    }

    private function availableChecker(User $actor, ?int $except = null): void
    {
        abort_if(ScreenshareCheck::where('checker_id', $actor->id)->where('status', 'claimed')
            ->when($except, fn ($query) => $query->where('id', '!=', $except))->exists(), 409);
    }

    private function assigned(ScreenshareCheck $check, User $actor): void
    {
        $this->authorize($actor);
        abort_unless($actor->role === 'admin' || $check->checker_id === $actor->id, 403);
        abort_unless($check->status === 'claimed', 409);
    }

    private function identity(?User $user): ?array
    {
        return $user ? $this->punishments->identity($user) : null;
    }

    private function presentMessage(object $row): array
    {
        $data = [
            'id' => (int) $row->id, 'from' => $row->from, 'text' => Crypt::decryptString($row->text),
            'source' => $row->source,
            'created_at' => CarbonImmutable::parse($row->created_at, config('app.timezone'))->toIso8601ZuluString(),
        ];
        if ($row->discord_message_id !== null) {
            $data['discord_message_id'] = $row->discord_message_id;
        }

        return $data;
    }

    private function publish(string $event, ScreenshareCheck $check, string $source, ?string $command = null, array $extra = []): void
    {
        $data = ['check' => $this->present($check)] + $extra;
        $this->events->record('screenshare.'.$event, $data);
        if ($command !== null && $source !== 'game') {
            $this->command($command, ['check' => $data['check']]);
        }
    }

    private function command(string $type, array $data): void
    {
        DB::table('minecraft_commands')->insert([
            'type' => 'screenshare.'.$type, 'data' => json_encode($data, JSON_THROW_ON_ERROR | JSON_UNESCAPED_UNICODE),
            'created_at' => now(),
        ]);
    }
}
