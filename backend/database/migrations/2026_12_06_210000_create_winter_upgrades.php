<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('winter_climbers', fn (Blueprint $table) => $table->json('upgrades')->nullable());
        Schema::create('winter_upgrade_orders', function (Blueprint $table) {
            $table->uuid('id')->primary();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->string('upgrade', 32);
            $table->unsignedTinyInteger('level');
            $table->unsignedInteger('price');
            $table->timestamp('created_at');
            $table->unique(['user_id', 'upgrade', 'level']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('winter_upgrade_orders');
        Schema::table('winter_climbers', fn (Blueprint $table) => $table->dropColumn('upgrades'));
    }
};
