<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('clan_wars', function (Blueprint $table) {
            $table->unsignedSmallInteger('rating_participation_points')->nullable();
            $table->unsignedSmallInteger('rating_win_bonus')->nullable();
        });
    }

    public function down(): void
    {
        Schema::table('clan_wars', function (Blueprint $table) {
            $table->dropColumn(['rating_participation_points', 'rating_win_bonus']);
        });
    }
};
