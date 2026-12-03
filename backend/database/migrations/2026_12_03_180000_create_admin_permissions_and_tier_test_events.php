<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration {
    public function up(): void
    {
        Schema::create('staff_permissions', function (Blueprint $table) {
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->string('permission', 64);
            $table->primary(['user_id', 'permission']);
        });

        Schema::create('tier_test_events', function (Blueprint $table) {
            $table->id();
            $table->foreignId('tier_test_id')->constrained()->cascadeOnDelete();
            $table->foreignId('actor_id')->nullable()->constrained('users')->nullOnDelete();
            $table->string('actor_name');
            $table->string('action', 24);
            $table->string('subject_name')->nullable();
            $table->timestamp('created_at');
            $table->index(['tier_test_id', 'id']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('tier_test_events');
        Schema::dropIfExists('staff_permissions');
    }
};
