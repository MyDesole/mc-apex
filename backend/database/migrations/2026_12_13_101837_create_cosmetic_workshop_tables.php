<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('cosmetic_projects', function (Blueprint $table): void {
            $table->uuid('id')->primary();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->string('title', 80);
            $table->string('category', 16);
            $table->json('document');
            $table->unsignedInteger('revision')->default(1);
            $table->timestamps();
            $table->index(['user_id', 'updated_at']);
        });
        Schema::create('cosmetic_submissions', function (Blueprint $table): void {
            $table->uuid('id')->primary();
            $table->uuid('project_id');
            $table->foreign('project_id')->references('id')->on('cosmetic_projects')->cascadeOnDelete();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->string('title', 80);
            $table->string('category', 16);
            $table->json('document');
            $table->string('status', 16)->default('pending');
            $table->string('slug', 64)->unique();
            $table->unsignedInteger('price')->nullable();
            $table->unsignedTinyInteger('author_percent')->default(30);
            $table->text('note')->nullable();
            $table->foreignId('reviewer_id')->nullable()->constrained('users')->nullOnDelete();
            $table->timestamps();
            $table->index(['status', 'created_at']);
        });
        Schema::create('cosmetic_sales', function (Blueprint $table): void {
            $table->id();
            $table->uuid('submission_id');
            $table->foreign('submission_id')->references('id')->on('cosmetic_submissions')->restrictOnDelete();
            $table->foreignId('buyer_id')->constrained('users')->restrictOnDelete();
            $table->foreignId('author_id')->constrained('users')->restrictOnDelete();
            $table->unsignedInteger('price');
            $table->unsignedInteger('royalty');
            $table->timestamp('created_at');
            $table->unique(['submission_id', 'buyer_id']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('cosmetic_sales');
        Schema::dropIfExists('cosmetic_submissions');
        Schema::dropIfExists('cosmetic_projects');
    }
};
