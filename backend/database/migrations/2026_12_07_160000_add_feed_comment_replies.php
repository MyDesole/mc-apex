<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('feed_comments', function (Blueprint $table) {
            $table->foreignId('parent_id')->nullable()->constrained('feed_comments')->cascadeOnDelete();
            $table->foreignId('reply_to_comment_id')->nullable()->constrained('feed_comments')->nullOnDelete();
            $table->index(['post_id', 'parent_id', 'id']);
        });
    }

    public function down(): void
    {
        Schema::table('feed_comments', function (Blueprint $table) {
            $table->dropForeign(['reply_to_comment_id']);
            $table->dropForeign(['parent_id']);
            $table->dropIndex(['post_id', 'parent_id', 'id']);
            $table->dropColumn(['parent_id', 'reply_to_comment_id']);
        });
    }
};
