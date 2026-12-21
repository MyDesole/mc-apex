<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('winter_climbers', function (Blueprint $table) {
            $table->id();
            $table->foreignId('user_id')->unique()->constrained()->cascadeOnDelete();
            $table->unsignedInteger('best_height')->default(0)->index();
            $table->timestamp('best_at')->nullable();
            $table->unsignedInteger('snowflakes')->default(0);
            $table->unsignedInteger('gifts')->default(0);
            $table->uuid('run_id');
            $table->unsignedInteger('sequence')->default(0);
            $table->unsignedInteger('base_tick')->default(0);
            $table->timestamp('run_started_at');
            $table->json('state');
            $table->timestamps();
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('winter_climbers');
    }
};
