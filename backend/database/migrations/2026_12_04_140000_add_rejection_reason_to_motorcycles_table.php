<?php

use Illuminate\Database\Migrations\Migration;
use Illuminate\Database\Schema\Blueprint;
use Illuminate\Support\Facades\Schema;

return new class extends Migration
{
    public function up(): void
    {
        if (! Schema::hasColumn('motorcycles', 'rejection_reason')) {
            Schema::table('motorcycles', function (Blueprint $table): void {
                $table->text('rejection_reason')->nullable()->after('moderation_status');
            });
        }
    }

    public function down(): void
    {
        if (Schema::hasColumn('motorcycles', 'rejection_reason')) {
            Schema::table('motorcycles', function (Blueprint $table): void {
                $table->dropColumn('rejection_reason');
            });
        }
    }
};
