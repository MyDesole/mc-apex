<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('client_cosmetics', function (Blueprint $table): void {
            $table->id();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->string('slug', 64);
            $table->string('category', 16);
            $table->boolean('equipped')->default(false);
            $table->timestamps();
            $table->unique(['user_id', 'slug']);
            $table->index(['user_id', 'category', 'equipped']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('client_cosmetics');
    }
};
