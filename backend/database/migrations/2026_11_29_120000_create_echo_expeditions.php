<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('echo_expeditions', function (Blueprint $table) {
            $table->id();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->string('mission', 24);
            $table->json('state');
            $table->unsignedInteger('revision')->default(0);
            $table->uuid('request_id')->nullable();
            $table->timestamp('completed_at')->nullable();
            $table->timestamps();
            $table->unique(['user_id', 'mission']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('echo_expeditions');
    }
};
