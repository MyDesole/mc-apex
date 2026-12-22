<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('dot_inbox_messages', function (Blueprint $table) {
            $table->id();
            $table->foreignId('owner_id')->constrained('users')->cascadeOnDelete();
            $table->string('sender', 12);
            $table->text('body');
            $table->timestamp('created_at');
            $table->index(['owner_id', 'id']);
            $table->index(['owner_id', 'sender', 'id']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('dot_inbox_messages');
    }
};
