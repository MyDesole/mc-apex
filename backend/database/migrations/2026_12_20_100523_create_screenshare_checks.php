<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('screenshare_stream', function (Blueprint $table): void {
            $table->unsignedTinyInteger('id')->primary();
        });
        DB::table('screenshare_stream')->insert(['id' => 1]);
        Schema::create('screenshare_checks', function (Blueprint $table): void {
            $table->id();
            $table->string('status', 16);
            $table->foreignId('suspect_id')->constrained('users')->restrictOnDelete();
            $table->foreignId('requested_by_id')->nullable()->constrained('users')->nullOnDelete();
            $table->foreignId('checker_id')->nullable()->constrained('users')->nullOnDelete();
            $table->string('reason', 1000);
            $table->timestamp('expires_at')->nullable()->index();
            $table->string('claimed_via', 16)->nullable();
            $table->timestamp('claimed_at')->nullable();
            $table->boolean('suspect_online')->default(true);
            $table->boolean('frozen')->default(false);
            $table->boolean('code_received')->default(false);
            $table->string('result', 16)->nullable();
            $table->text('comment')->nullable();
            $table->timestamp('finished_at')->nullable();
            $table->timestamp('messages_purged_at')->nullable();
            $table->foreignId('punishment_id')->nullable()->constrained('punishments')->nullOnDelete();
            $table->timestamps();
            $table->index(['suspect_id', 'status']);
            $table->index(['checker_id', 'status']);
        });
        Schema::create('screenshare_messages', function (Blueprint $table): void {
            $table->id();
            $table->foreignId('check_id')->constrained('screenshare_checks')->cascadeOnDelete();
            $table->string('from', 16);
            $table->text('text');
            $table->string('source', 16);
            $table->string('discord_message_id', 24)->nullable()->unique();
            $table->timestamp('created_at');
        });
        Schema::table('discord_idempotency', function (Blueprint $table): void {
            $table->text('headers')->nullable();
            $table->unsignedBigInteger('screenshare_check_id')->nullable()->index();
        });
        Schema::table('punishments', function (Blueprint $table): void {
            $table->index(['issued_by_id', 'type', 'created_at'], 'punishments_helper_limit');
        });
    }

    public function down(): void
    {
        Schema::table('punishments', fn (Blueprint $table) => $table->dropIndex('punishments_helper_limit'));
        Schema::table('discord_idempotency', function (Blueprint $table): void {
            $table->dropIndex(['screenshare_check_id']);
            $table->dropColumn(['headers', 'screenshare_check_id']);
        });
        Schema::dropIfExists('screenshare_messages');
        Schema::dropIfExists('screenshare_checks');
        Schema::dropIfExists('screenshare_stream');
    }
};
