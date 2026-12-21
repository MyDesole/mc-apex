<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('tier_tests', function (Blueprint $table) {
            $table->timestamp('feedback_available_at')->nullable();
            $table->timestamp('feedback_dismissed_at')->nullable();
            $table->index(['user_id', 'status', 'feedback_dismissed_at'], 'tier_tests_feedback_pending');
        });

        Schema::create('tier_test_feedback', function (Blueprint $table) {
            $table->id();
            $table->foreignId('tier_test_id')->unique()->constrained()->cascadeOnDelete();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->foreignId('tester_id')->constrained('users')->cascadeOnDelete();
            $table->unsignedTinyInteger('rating');
            $table->text('comment')->nullable();
            $table->timestamps();
            $table->index(['tester_id', 'created_at']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('tier_test_feedback');
        Schema::table('tier_tests', function (Blueprint $table) {
            $table->dropIndex('tier_tests_feedback_pending');
            $table->dropColumn(['feedback_available_at', 'feedback_dismissed_at']);
        });
    }
};
