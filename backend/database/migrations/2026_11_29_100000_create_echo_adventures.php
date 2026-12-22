<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('echo_adventures', function (Blueprint $table) {
            $table->foreignId('user_id')->primary()->constrained()->cascadeOnDelete();
            $table->unsignedTinyInteger('chapter')->default(1);
            $table->timestamp('intro_seen_at')->nullable();
            $table->json('evidence');
            $table->json('visits');
            $table->json('quests');
            $table->json('activities');
            $table->json('decisions');
            $table->string('ending', 24)->nullable();
            $table->json('ending_history');
            $table->timestamp('completed_at')->nullable();
            $table->timestamps();
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('echo_adventures');
    }
};
