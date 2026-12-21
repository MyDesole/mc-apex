<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        if (DB::getDriverName() === 'mysql') {
            $type = (string) (DB::selectOne("SHOW COLUMNS FROM users LIKE 'role'")->Type ?? '');
            if (str_starts_with($type, 'enum(') && ! str_contains($type, "'screensharer'")) {
                $roles = substr($type, 0, -1).",'screensharer')";
                DB::statement("ALTER TABLE users MODIFY role {$roles} NOT NULL DEFAULT 'user'");
            }
        }

        Schema::table('users', function (Blueprint $table): void {
            $table->string('discord_id', 20)->nullable()->unique();
            $table->string('discord_username', 64)->nullable();
            $table->timestamp('discord_linked_at')->nullable();
            $table->string('discord_previous_id', 20)->nullable();
            $table->timestamp('discord_relink_at')->nullable();
        });

        Schema::create('discord_link_codes', function (Blueprint $table): void {
            $table->string('discord_id', 20)->primary();
            $table->string('discord_username', 64);
            $table->string('digest', 64)->unique();
            $table->timestamp('expires_at')->index();
        });

        Schema::create('discord_events', function (Blueprint $table): void {
            $table->id();
            $table->string('type', 64);
            $table->json('payload');
            $table->timestamp('created_at')->index();
        });

        Schema::create('discord_event_stream', function (Blueprint $table): void {
            $table->unsignedTinyInteger('id')->primary();
        });
        DB::table('discord_event_stream')->insert(['id' => 1]);

        Schema::create('discord_idempotency', function (Blueprint $table): void {
            $table->uuid('key')->primary();
            $table->string('fingerprint', 64);
            $table->unsignedSmallInteger('status')->nullable();
            $table->text('response')->nullable();
            $table->timestamp('expires_at')->index();
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('discord_idempotency');
        Schema::dropIfExists('discord_event_stream');
        Schema::dropIfExists('discord_events');
        Schema::dropIfExists('discord_link_codes');

        Schema::table('users', function (Blueprint $table): void {
            $table->dropUnique(['discord_id']);
            $table->dropColumn(['discord_id', 'discord_username', 'discord_linked_at', 'discord_previous_id', 'discord_relink_at']);
        });
    }
};
