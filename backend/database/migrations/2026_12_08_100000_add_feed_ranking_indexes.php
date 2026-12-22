<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('feed_post_views', fn (Blueprint $t) => $t->index(['viewer_hash', 'post_id'], 'feed_views_viewer_posts'));
        Schema::table('feed_comments', fn (Blueprint $t) => $t->index(['user_id', 'created_at', 'post_id'], 'feed_comments_user_activity'));
        Schema::table('feed_posts', fn (Blueprint $t) => $t->index(['user_id', 'created_at'], 'feed_posts_user_hour'));
    }

    public function down(): void
    {
        Schema::table('feed_post_views', fn (Blueprint $t) => $t->dropIndex('feed_views_viewer_posts'));
        Schema::table('feed_comments', fn (Blueprint $t) => $t->dropIndex('feed_comments_user_activity'));
        Schema::table('feed_posts', fn (Blueprint $t) => $t->dropIndex('feed_posts_user_hour'));
    }
};
