<?php

namespace App\Domains\Core\Controllers\Api;

use App\Domains\Players\Services\MarketService;
use App\Domains\Players\Services\PersonalFarmService;
use App\Domains\Players\Services\PetArenaService;
use App\Domains\Players\Services\PetBreedingService;
use App\Domains\Players\Services\PetExpeditionService;
use App\Domains\Players\Services\PetFarmService;
use App\Domains\Players\Services\PetService;
use App\Domains\Players\Services\RaidService;
use App\Domains\Players\Services\RatingService;
use App\Domains\Players\Services\WorldService;
use App\Domains\Players\Support\Dungeons;
use App\Domains\Players\Support\PetFarmTiers;
use App\Domains\Players\Support\PetPerks;
use App\Domains\Players\Support\PetTalents;
use App\Http\Controllers\Controller;
use Illuminate\Http\JsonResponse;

/** Public reference data only: prices and limits follow the game constants. */
final class GuidesController extends Controller
{
    public function __invoke(RatingService $rating): JsonResponse
    {
        return response()->json([
            'rating' => $rating->weights(),
            'world' => [
                'citadel_price' => WorldService::CITADEL_PRICE,
                'max_level' => PetService::MAX_LEVEL,
                'care' => PetService::ACTIONS,
                'perks' => collect(PetPerks::LIST)->map(fn ($perk, $level) => ['level' => $level, 'text' => $perk[1]])->values(),
                'farm' => ['prices' => PetFarmTiers::COMMON_FARM_PRICE, 'growth' => PetFarmTiers::COMMON_FARM_GROWTH, 'stock' => PetFarmService::STOCK, 'names' => PetFarmTiers::NAMES, 'deposit' => PetFarmService::DEPOSIT_SHARE, 'hold_hours' => PetFarmService::HOLD_HOURS, 'reservations' => PetFarmService::MAX_RESERVATIONS, 'daily_buys' => PetFarmService::BUYS_PER_DAY, 'shelf_hours' => PetFarmService::SHELF_HOURS],
                'personal' => ['price' => PersonalFarmService::PRICE, 'plots' => PersonalFarmService::PLOTS, 'daily_plants' => PersonalFarmService::PLANTS_PER_DAY, 'seeds' => PetFarmTiers::PERSONAL_FARM],
                'breeding' => ['price' => PetBreedingService::MATING_COST, 'hours' => PetBreedingService::MATING_HOURS, 'daily' => PetBreedingService::MATING_PER_DAY, 'cross_price' => PetBreedingService::CROSS_COST, 'cross_step' => PetBreedingService::CROSS_STEP, 'energy_cost' => PetBreedingService::ENERGY_COST, 'energy_max' => PetBreedingService::ENERGY_MAX, 'energy_regen' => PetBreedingService::ENERGY_REGEN],
                'expeditions' => collect(PetExpeditionService::ZONES)->map(fn ($zone, $key) => ['key' => $key] + $zone)->values(),
                'arena' => ['daily' => PetArenaService::DAILY_FIGHTS, 'extra_base' => PetArenaService::EXTRA_FIGHT_BASE, 'extra_step' => PetArenaService::EXTRA_FIGHT_STEP],
                'dungeons' => ['list' => collect(Dungeons::DUNGEONS)->map(fn ($d, $key) => ['key' => $key, 'name' => $d['name'], 'level' => $d['min_level'], 'floors' => $d['floors'], 'rarity' => $d['min_rarity'] ?? null, 'requires' => $d['requires'] ?? null])->values(), 'daily' => Dungeons::DAILY_RUNS, 'extra_base' => Dungeons::EXTRA_RUN_BASE, 'extra_step' => Dungeons::EXTRA_RUN_STEP, 'squad_min' => Dungeons::SQUAD_MIN, 'squad_max' => Dungeons::SQUAD_MAX],
                'talents' => ['respec' => PetTalents::RESPEC_COST, 'branches' => collect(PetTalents::BRANCHES)->map(fn ($branch) => ['name' => $branch['name'], 'text' => $branch['text']])->values()],
                'raid' => ['slots' => RaidService::SLOTS, 'lobby_minutes' => RaidService::LOBBY_MINUTES, 'round_seconds' => RaidService::ROUND_SECONDS, 'level' => RaidService::MIN_LEVEL, 'min_members' => RaidService::MIN_MEMBERS, 'max_members' => RaidService::MAX_MEMBERS, 'reward' => RaidService::REWARD, 'afk_limit' => RaidService::AFK_LIMIT, 'ban_hours' => RaidService::BAN_HOURS],
                'market' => ['fee' => MarketService::FEE_SHARE, 'max_active' => MarketService::MAX_ACTIVE, 'hours' => MarketService::HOURS, 'min_days' => MarketService::MIN_ACCOUNT_DAYS, 'max_price' => MarketService::MAX_PRICE],
            ],
        ]);
    }
}
