<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::create('staff_roles', function (Blueprint $table) {
            $table->id();
            $table->string('name', 64)->unique();
            $table->string('description', 240)->default('');
            $table->timestamps();
        });

        Schema::create('staff_role_permissions', function (Blueprint $table) {
            $table->foreignId('staff_role_id')->constrained()->cascadeOnDelete();
            $table->string('permission', 64);
            $table->primary(['staff_role_id', 'permission']);
            $table->index(['permission', 'staff_role_id']);
        });

        Schema::create('staff_role_users', function (Blueprint $table) {
            $table->foreignId('staff_role_id')->constrained()->cascadeOnDelete();
            $table->foreignId('user_id')->constrained()->cascadeOnDelete();
            $table->primary(['staff_role_id', 'user_id']);
            $table->index(['user_id', 'staff_role_id']);
        });
    }

    public function down(): void
    {
        Schema::dropIfExists('staff_role_users');
        Schema::dropIfExists('staff_role_permissions');
        Schema::dropIfExists('staff_roles');
    }
};
