<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        Schema::table('motorcycles', function (Blueprint $table) {
            $table->unsignedBigInteger('motorcycle_model_id')->nullable()->change();
            $table->string('custom_brand', 80)->nullable()->after('motorcycle_model_id');
            $table->string('custom_model_name', 120)->nullable()->after('custom_brand');
            $table->index('custom_brand');
        });

        Schema::table('motorcycle_inspections', function (Blueprint $table) {
            $table->foreignId('motorcycle_model_id')
                ->nullable()
                ->after('motorcycle_id')
                ->constrained('motorcycle_models')
                ->nullOnDelete();
            $table->string('custom_brand', 80)->nullable()->after('motorcycle_model_id');
            $table->string('custom_model_name', 120)->nullable()->after('custom_brand');
        });
    }

    public function down(): void
    {
        Schema::table('motorcycle_inspections', function (Blueprint $table) {
            $table->dropForeign(['motorcycle_model_id']);
            $table->dropColumn(['motorcycle_model_id', 'custom_brand', 'custom_model_name']);
        });

        Schema::table('motorcycles', function (Blueprint $table) {
            $table->dropIndex(['custom_brand']);
            $table->dropColumn(['custom_brand', 'custom_model_name']);
        });
    }
};
