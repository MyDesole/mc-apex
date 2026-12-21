<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\DB;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('punishments', function (Blueprint $table): void {
            $table->id();
            $table->foreignId('target_id')->constrained('users')->cascadeOnDelete();
            $table->foreignId('issued_by_id')->nullable()->constrained('users')->nullOnDelete();
            $table->foreignId('lifted_by_id')->nullable()->constrained('users')->nullOnDelete();
            $table->string('type', 16);
            $table->string('status', 12);
            $table->string('source', 12);
            $table->boolean('issued_by_console')->default(false);
            $table->boolean('lifted_by_console')->default(false);
            $table->text('reason');
            $table->text('evidence_url')->nullable();
            $table->uuid('group_id')->nullable();
            $table->dateTime('expires_at')->nullable();
            $table->dateTime('lifted_at')->nullable();
            $table->text('lift_reason')->nullable();
            $table->dateTime('created_at');
            $table->index(['target_id', 'type', 'status']);
            $table->index(['status', 'expires_at']);
            $table->index(['issued_by_id', 'created_at']);
        });

        Schema::create('minecraft_commands', function (Blueprint $table): void {
            $table->id();
            $table->string('type', 48);
            $table->json('data');
            $table->dateTime('completed_at')->nullable()->index();
            $table->boolean('ok')->nullable();
            $table->text('details')->nullable();
            $table->dateTime('created_at');
        });

        Schema::create('minecraft_login_addresses', function (Blueprint $table): void {
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->char('address_digest', 64);
            $table->dateTime('last_seen_at')->index();
            $table->primary(['user_id', 'address_digest']);
            $table->index(['address_digest', 'last_seen_at']);
        });

        Schema::create('staff_warnings', function (Blueprint $table): void {
            $table->id();
            $table->foreignId('target_id')->constrained('users')->cascadeOnDelete();
            $table->foreignId('issued_by_id')->nullable()->constrained('users')->nullOnDelete();
            $table->foreignId('revoked_by_id')->nullable()->constrained('users')->nullOnDelete();
            $table->text('reason');
            $table->text('revoke_reason')->nullable();
            $table->dateTime('created_at');
            $table->dateTime('revoked_at')->nullable();
            $table->index(['target_id', 'revoked_at']);
        });

        Schema::table('users', function (Blueprint $table): void {
            $table->dateTime('banned_until')->nullable()->change();
        });

        $now = now();
        DB::table('users')->where('is_banned', true)->chunkById(500, function ($users) use ($now): void {
            DB::table('punishments')->insert($users->map(fn ($user) => [
                'target_id' => $user->id,
                'issued_by_id' => $user->banned_by,
                'type' => 'ban',
                'status' => $user->banned_until && $now->gte($user->banned_until) ? 'expired' : 'active',
                'source' => 'site',
                'reason' => $user->ban_reason ?: 'Перенесено из прежней системы',
                'expires_at' => $user->banned_until,
                'created_at' => $now,
            ])->all());
        });

        DB::table('users')->where('support_banned', true)->chunkById(500, function ($users) use ($now): void {
            DB::table('punishments')->insert($users->map(fn ($user) => [
                'target_id' => $user->id, 'type' => 'ticketban', 'status' => 'active', 'source' => 'site',
                'reason' => 'Перенесено из прежней системы поддержки', 'created_at' => $now,
            ])->all());
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('staff_warnings');
        Schema::dropIfExists('minecraft_login_addresses');
        Schema::dropIfExists('minecraft_commands');
        Schema::dropIfExists('punishments');
    }
};
