<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('launcher_preferences', function (Blueprint $table): void {
            $table->foreignId('user_id')->primary()->constrained()->cascadeOnDelete();
            $table->text('preferences');
            $table->timestamp('updated_at');
        });
        Schema::create('launcher_invites', function (Blueprint $table): void {
            $table->uuid('id')->primary();
            $table->foreignId('sender_id')->constrained('users')->cascadeOnDelete();
            $table->foreignId('recipient_id')->constrained('users')->cascadeOnDelete();
            $table->string('kind', 12);
            $table->timestamp('expires_at')->index();
            $table->timestamp('created_at');
            $table->index(['recipient_id', 'expires_at']);
            $table->unique(['sender_id', 'recipient_id']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('launcher_invites');
        Schema::dropIfExists('launcher_preferences');
    }
};
