<?php

namespace App\Domains\Clan\Services;

use App\Domains\Clan\Models\ClanMember;
use App\Domains\Tiers\Models\TierTest;
use Illuminate\Support\Collection;

class ClanWarEligibility
{
    public static function testedIds(array $ids): array
    {
        return TierTest::query()->whereIn('user_id', $ids)
            ->where('status', 'completed')->whereNotNull('result_tier')
            ->distinct()->pluck('user_id')->map(fn ($id) => (int) $id)->all();
    }

    public static function status(?ClanMember $member, ?bool $tested = null, ?bool $frozen = null): array
    {
        $tested ??= $member && in_array($member->user_id, self::testedIds([$member->user_id]), true);
        $frozen ??= (bool) $member?->clan?->frozen_at;
        $seniority = $member?->seniority;
        $reason = match (true) {
            !$member => 'Для участия в КВ нужно состоять в клане.',
            !$tested => 'Для участия в КВ нужно пройти тир-тест.',
            $frozen => 'Клан заморожен. Участие в КВ доступно после разморозки.',
            !$seniority['war_unlocked'] => 'Для участия в КВ нужно провести в этом клане 7 полных дней.',
            default => null,
        };

        return ['can_join' => $reason === null, 'has_tier_test' => (bool) $tested,
            'reason' => $reason, 'seniority' => $seniority];
    }

    public static function annotate(Collection $members, bool $frozen): void
    {
        $tested = array_flip(self::testedIds($members->pluck('user_id')->all()));
        foreach ($members as $member) {
            $member->setAttribute('war_eligibility', self::status($member, isset($tested[$member->user_id]), $frozen));
        }
    }
}
