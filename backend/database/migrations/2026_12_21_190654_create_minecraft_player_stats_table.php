<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('minecraft_player_stats', function (Blueprint $table): void {
            $table->id();
            $table->string('minecraft_username', 16);
            $table->string('mode', 16);
            $table->string('key', 24);
            $table->unsignedBigInteger('value');
            $table->timestamps();
            $table->unique(['minecraft_username', 'mode', 'key'], 'minecraft_stats_identity');
            $table->index(['mode', 'key', 'value'], 'minecraft_stats_leaderboard');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('minecraft_player_stats');
    }
};
