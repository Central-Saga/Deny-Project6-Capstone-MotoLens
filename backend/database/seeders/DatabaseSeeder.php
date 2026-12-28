<?php

namespace Database\Seeders;

use Illuminate\Database\Seeder;

class DatabaseSeeder extends Seeder
{
    /**
     * Seed data referensi dan data demo MotoLens. Aman dijalankan berulang (idempotent).
     * Di APP_ENV=production, data demo (termasuk UserSeeder) dilewati kecuali opt-in eksplisit aktif.
     */
    public function run(): void
    {
        $this->call([
            RolePermissionSeeder::class,
            MotorcycleModelSeeder::class,
        ]);

        if (app()->isProduction() && config('motolens.seed.allow_production_seeding', false) !== true) {
            $this->command?->warn(
                'Demo seeding (UserSeeder, MotorcycleSeeder, InquirySeeder) dilewati di environment production. '
                .'Aktifkan MOTOLENS_ALLOW_PRODUCTION_DEMO_SEED=true bersama DEMO_ADMIN_PASSWORD & DEMO_USER_PASSWORD yang kuat jika memang diperlukan.'
            );

            return;
        }

        $this->call([
            UserSeeder::class,
            MotorcycleSeeder::class,
            InquirySeeder::class,
        ]);
    }
}
