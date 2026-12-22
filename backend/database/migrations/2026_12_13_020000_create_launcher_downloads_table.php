<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('launcher_downloads', function (Blueprint $table): void {
            $table->id();
            $table->string('visitor_hash', 64)->index();
            $table->foreignId('user_id')->nullable()->constrained()->nullOnDelete();
            $table->string('version', 24)->index();
            $table->unsignedInteger('download_count')->default(1);
            $table->timestamp('first_downloaded_at')->index();
            $table->timestamp('last_downloaded_at')->index();
            $table->unique(['visitor_hash', 'version']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('launcher_downloads');
    }
};
