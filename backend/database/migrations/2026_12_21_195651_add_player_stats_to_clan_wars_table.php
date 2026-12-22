<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('clan_wars', function (Blueprint $table): void {
            $table->json('player_stats')->nullable();
        });
    }

    public function down(): void
    {
        Schema::table('clan_wars', function (Blueprint $table): void {
            $table->dropColumn('player_stats');
        });
    }
};
