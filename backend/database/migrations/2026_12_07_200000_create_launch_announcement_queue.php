<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('user_launch_announcements', function (Blueprint $table) {
            $table->foreignId('user_id')->primary()->constrained()->cascadeOnDelete();
            $table->unsignedInteger('login_counter')->default(0);
            $table->timestamp('feed_acknowledged_at')->nullable();
            $table->unsignedInteger('feed_ack_login_counter')->nullable();
            $table->timestamp('winter_acknowledged_at')->nullable();
        });
        Schema::create('launch_announcement_logins', function (Blueprint $table) {
            $table->id();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->char('login_hash', 64);
            $table->unsignedInteger('ordinal');
            $table->unique(['user_id', 'login_hash']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('launch_announcement_logins');
        Schema::dropIfExists('user_launch_announcements');
    }
};
