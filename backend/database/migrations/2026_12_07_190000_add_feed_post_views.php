<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('feed_posts', function (Blueprint $table) {
            $table->unsignedBigInteger('views_count')->default(0);
        });
        Schema::create('feed_post_views', function (Blueprint $table) {
            $table->id();
            $table->foreignId('post_id')->constrained('feed_posts')->cascadeOnDelete();
            $table->char('viewer_hash', 64);
            $table->timestamp('created_at');
            $table->unique(['post_id', 'viewer_hash']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('feed_post_views');
        Schema::table('feed_posts', fn (Blueprint $table) => $table->dropColumn('views_count'));
    }
};
