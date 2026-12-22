<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('winter_launch_impressions', function (Blueprint $table) {
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->string('campaign', 64);
            $table->timestamp('shown_at');
            $table->primary(['user_id', 'campaign']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('winter_launch_impressions');
    }
};
