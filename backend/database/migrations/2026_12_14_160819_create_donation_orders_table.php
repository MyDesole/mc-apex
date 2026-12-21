<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('donation_orders', function (Blueprint $table): void {
            $table->id();
            $table->uuid('public_id')->unique();
            $table->foreignId('user_id')->constrained()->restrictOnDelete();
            $table->string('rank', 32);
            $table->string('title');
            $table->unsignedInteger('amount');
            $table->unsignedSmallInteger('days');
            $table->string('nickname', 16);
            $table->string('email');
            $table->boolean('is_test');
            $table->string('status', 32)->default('pending');
            $table->text('payment_secret');
            $table->json('legal_snapshot');
            $table->timestamp('accepted_at');
            $table->timestamp('paid_at')->nullable();
            $table->timestamp('fulfilled_at')->nullable();
            $table->timestamps();
            $table->index(['user_id', 'created_at']);
            $table->index(['is_test', 'status']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('donation_orders');
    }
};
