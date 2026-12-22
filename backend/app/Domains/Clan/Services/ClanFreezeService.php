<?php
namespace App\Domains\Clan\Services;
use App\Domains\Clan\Models\Clan;
use App\Domains\Clan\Models\ClanMember;
use App\Domains\Players\Services\RatingService;
use App\Domains\Users\Models\User;
use App\Domains\Wallet\Services\CoinService;
use Illuminate\Support\Facades\DB;
use Illuminate\Validation\ValidationException;
class ClanFreezeService
{
    public const THAW_COST = 10000;
    public const CREATE_COST = 20000;
    public function freezeDue(?int $onlyId = null): int {
        $ids=Clan::whereNull('frozen_at')->when($onlyId,fn ($q)=>$q->whereKey($onlyId))
            ->whereRaw('COALESCE(last_activity_at, created_at) <= ?', [now()->subWeek()])->pluck('id');
        $count=0;
        foreach ($ids as $id) {
            $count += DB::transaction(function () use ($id) {
                $clan=Clan::whereKey($id)->lockForUpdate()->first();
                if (!$clan || $clan->frozen_at || ($clan->last_activity_at ?? $clan->created_at)->gt(now()->subWeek())) return 0;
                $clan->forceFill(['frozen_at'=>now()])->save();
                $this->refreshScores($clan);
                return 1;
            }, 3);
        }
        return $count;
    }
    public function thaw(User $user, int $clanId): Clan {
        $this->freezeDue($clanId);
        return DB::transaction(function () use ($user,$clanId) {
            $clan=Clan::whereKey($clanId)->lockForUpdate()->firstOrFail();
            abort_unless($clan->isLeader($user->id),403,'Разморозить клан может только глава.');
            if (!$clan->frozen_at) throw ValidationException::withMessages(['clan'=>'Клан уже активен.']);
            try { CoinService::credit($user,-self::THAW_COST,'clan_thaw','Разморозка клана '.$clan->name); }
            catch (\RuntimeException $e) { throw ValidationException::withMessages(['balance'=>$e->getMessage()]); }
            $clan->forceFill(['frozen_at'=>null,'last_activity_at'=>now()])->save();
            $this->refreshScores($clan);
            return $clan->fresh();
        },3);
    }
    private function refreshScores(Clan $clan): void {
        $ids=ClanMember::where('clan_id',$clan->id)->pluck('user_id')->merge(
            DB::table('clan_war_participants')->where('clan_id',$clan->id)->pluck('user_id'))->unique();
        app(RatingService::class)->recalculate($ids);
    }
}
