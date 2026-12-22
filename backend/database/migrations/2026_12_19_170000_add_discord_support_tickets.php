<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('support_tickets', function (Blueprint $table): void {
            $table->string('source', 8)->default('site');
        });
        Schema::table('support_messages', function (Blueprint $table): void {
            $table->string('source', 8)->default('site');
            $table->string('discord_message_id', 20)->nullable()->unique();
            $table->json('attachments')->nullable();
        });
        Schema::table('users', function (Blueprint $table): void {
            $table->boolean('support_banned')->default(false);
        });
    }

    public function down(): void
    {
        Schema::table('users', function (Blueprint $table): void {
            $table->dropColumn('support_banned');
        });
        Schema::table('support_messages', function (Blueprint $table): void {
            $table->dropUnique(['discord_message_id']);
            $table->dropColumn(['source', 'discord_message_id', 'attachments']);
        });
        Schema::table('support_tickets', function (Blueprint $table): void {
            $table->dropColumn('source');
        });
    }
};
