<?php

namespace Database\Seeders;

use App\Domains\Tiers\Models\TierTest;
use App\Domains\Tiers\Models\TierTestFeedback;
use App\Domains\Users\Models\User;
use Illuminate\Database\Seeder;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Hash;

/** Local preview only; not called by DatabaseSeeder. */
class TierTestFeedbackDemoSeeder extends Seeder
{
    public function run(): void
    {
        if (! app()->environment('local')) {
            throw new \RuntimeException('Демо отзывов можно создавать только локально.');
        }
        $player = User::firstOrCreate(['username' => 'FeedbackDemo'], [
            'email' => 'feedback-preview@example.test', 'email_verified_at' => now(),
            'password' => Hash::make('apex-local-123'), 'role' => 'admin',
        ]);
        $tester = User::firstOrCreate(['username' => 'FeedbackTester'], [
            'email' => 'feedback-tester@example.test', 'email_verified_at' => now(),
            'password' => Hash::make('apex-local-123'), 'role' => 'tester',
        ]);
        DB::table('staff_permissions')->updateOrInsert(['user_id' => $player->id, 'permission' => 'tester-roster']);
        $preview = TierTest::firstOrCreate([
            'user_id' => $player->id, 'notes' => 'Локальная демонстрация обязательного отзыва',
        ], ['tester_id' => $tester->id, 'mode' => 'pvp', 'status' => 'completed', 'result_tier' => 'B', 'result_score' => 64, 'completed_at' => now()]);
        $sample = TierTest::firstOrCreate([
            'user_id' => $player->id, 'notes' => 'Локальная демонстрация отзыва в админке',
        ], ['tester_id' => $tester->id, 'mode' => 'bedwars', 'status' => 'completed', 'result_tier' => 'A', 'result_score' => 82, 'completed_at' => now()]);
        TierTestFeedback::firstOrCreate(['tier_test_id' => $sample->id], [
            'user_id' => $player->id, 'tester_id' => $tester->id, 'rating' => 4,
            'comment' => 'Объяснил оценки и подсказал, что потренировать. Спасибо!',
        ]);
        $this->command->info('Демо: FeedbackDemo / apex-local-123. Окно после теста #'.$preview->id);
    }
}
