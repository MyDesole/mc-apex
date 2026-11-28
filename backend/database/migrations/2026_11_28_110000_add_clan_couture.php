<?php
use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;
return new class extends Migration {
    public function up(): void { Schema::table('clans', function(Blueprint $table) {
        $table->json('cosmetics_owned')->nullable();
        $table->json('cosmetics_equipped')->nullable();
    }); }
    public function down(): void { Schema::table('clans', fn(Blueprint $table) => $table->dropColumn(['cosmetics_owned','cosmetics_equipped'])); }
};
