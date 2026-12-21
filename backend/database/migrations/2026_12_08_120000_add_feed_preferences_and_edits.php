<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('feed_posts', fn (Blueprint $t) => $t->timestamp('edited_at')->nullable());
        Schema::table('feed_comments', fn (Blueprint $t) => $t->timestamp('edited_at')->nullable());
        Schema::create('feed_preferences', function (Blueprint $t) {
            $t->id();
            $t->foreignId('user_id')->constrained()->cascadeOnDelete();
            $t->string('kind', 20);
            $t->unsignedBigInteger('target_id');
            $t->timestamp('created_at');
            $t->unique(['user_id', 'kind', 'target_id']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('feed_preferences');
        Schema::table('feed_posts', fn (Blueprint $t) => $t->dropColumn('edited_at'));
        Schema::table('feed_comments', fn (Blueprint $t) => $t->dropColumn('edited_at'));
    }
};
