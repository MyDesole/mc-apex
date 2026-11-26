<?php
use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;
use Illuminate\Support\Facades\DB;
return new class extends Migration {
    public function up(): void {
        Schema::table('clans', function (Blueprint $table) {
            $table->timestamp('frozen_at')->nullable()->index();
            $table->timestamp('last_activity_at')->nullable()->index();
        });
        DB::statement('UPDATE clans SET last_activity_at = COALESCE((SELECT MAX(created_at) FROM clan_checkins WHERE clan_checkins.clan_id = clans.id), created_at, CURRENT_TIMESTAMP)');
    }
    public function down(): void {
        Schema::table('clans', fn (Blueprint $table) => $table->dropColumn(['frozen_at', 'last_activity_at']));
    }
};
