<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('winter_launch_impressions', fn (Blueprint $table) => $table->timestamp('dismissed_at')->nullable());
    }

    public function down(): void
    {
        Schema::table('winter_launch_impressions', fn (Blueprint $table) => $table->dropColumn('dismissed_at'));
    }
};
