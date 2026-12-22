<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('winter_climbers', function (Blueprint $table) {
            $table->unsignedInteger('life_purchases')->default(0);
        });
    }

    public function down(): void
    {
        Schema::table('winter_climbers', fn (Blueprint $table) => $table->dropColumn('life_purchases'));
    }
};
