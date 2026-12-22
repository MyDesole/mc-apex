<?php

namespace App\Domains\Players\Resources;

use App\Domains\Users\Models\User;
use Illuminate\Http\Request;
use Illuminate\Http\Resources\Json\JsonResource;

/** @property User $resource */
class PlayerProfileResource extends JsonResource
{
    public function toArray(Request $request): array
    {
        $user = $this->resource;

        return array_merge($user->only([
            'id', 'username', 'minecraft_username', 'skin_version', 'role', 'is_verified',
            'avatar', 'avatar_url', 'cover_url', 'bio', 'status', 'quote', 'socials',
            'discord_tag', 'created_at', 'days_on_platform', 'favorite_modes',
            'tier', 'tier_score', 'tier_tested', 'rating_points', 'bridge_primary',
            'display_rank', 'clan_color', 'clan_tag', 'clan_joined_at',
            'accent_color', 'banner_color', 'avatar_frame', 'card_theme', 'card_background_url',
            'chat_bubble', 'name_effect', 'name_icon', 'profile_title', 'skin_backdrop',
            'cursor_trail', 'profile_effect', 'profile_entrance', 'profile_layout',
            'profile_blocks', 'profile_page', 'profile_mode', 'profile_pet',
            'profile_pets', 'pet_traits', 'pet_name', 'donor_showcase',
            'equipped_badges', 'featured_achievements', 'featured_achievements_list',
        ]), [
            'clan_member' => $user->clanMember ? [
                'role' => $user->clanMember->role,
                'clan' => $user->clanMember->clan?->only([
                    'id', 'name', 'tag', 'avatar_url', 'banner_color', 'members_count', 'power', 'frozen_at',
                ]),
            ] : null,
            'friends_all' => $user->friends_all->map(fn (User $friend) => $friend->only([
                'id', 'username', 'avatar_url', 'cover_url', 'tier', 'role', 'is_verified',
                'status', 'bio', 'quote', 'favorite_modes', 'days_on_platform',
                'accent_color', 'banner_color', 'name_effect', 'name_icon', 'avatar_frame',
                'discord_tag',
            ]))->all(),
            /*
             * Готовый признак: странице проще проверить одно поле, чем
             * сверять роль со списком. Персонал не участвует в рейтинге.
             */
            'is_staff' => $user->isStaff(),
            'staff' => $user->isStaffMember(),
            // Вне рейтинга: профиль прячет место и разбор очков
            'is_unranked' => $user->isUnranked(),

            // Единой связи aspects у User нет: это два разных отношения
            'aspects' => [
                'pvp' => $user->aspectPvp,
                'bedwars' => $user->aspectBedwars,
            ],
            'all_achievements' => $user->relationLoaded('achievements')
                ? $user->achievements->map(fn ($achievement) => [
                    'id' => $achievement->id,
                    'name' => $achievement->name,
                    'icon' => $achievement->icon,
                    'color' => $achievement->color,
                    'description' => $achievement->description,
                    'points' => $achievement->points,
                    'earned_at' => $achievement->pivot->earned_at ?? null,
                ])->values()->all()
                : [],
        ]);
    }
}
