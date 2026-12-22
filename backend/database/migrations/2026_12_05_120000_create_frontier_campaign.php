<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('frontier_campaigns', function (Blueprint $table) {
            $table->unsignedSmallInteger('id')->primary();
            $table->json('state')->nullable();
        });
        DB::table('frontier_campaigns')->insert(['id' => 1]);

        Schema::create('frontier_awards', function (Blueprint $table) {
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->unsignedTinyInteger('week');
            $table->primary(['user_id', 'week']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('frontier_awards');
        Schema::dropIfExists('frontier_campaigns');
    }
};
