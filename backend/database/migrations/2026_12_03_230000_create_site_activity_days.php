<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('site_activity_days', function (Blueprint $table) {
            $table->date('day');
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->primary(['day', 'user_id']);
            $table->index('user_id');
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('site_activity_days');
    }
};
