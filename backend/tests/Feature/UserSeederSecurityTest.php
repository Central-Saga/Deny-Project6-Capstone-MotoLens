<?php

namespace Tests\Feature;

use App\Models\MotorcycleModel;
use App\Models\User;
use Database\Seeders\DatabaseSeeder;
use Database\Seeders\RolePermissionSeeder;
use Database\Seeders\UserSeeder;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\Storage;
use RuntimeException;
use Spatie\Permission\Models\Role;
use Tests\TestCase;

class UserSeederSecurityTest extends TestCase
{
    use RefreshDatabase;

    public function test_user_seeder_fails_safely_when_demo_admin_password_is_missing_or_empty(): void
    {
        $this->seed(RolePermissionSeeder::class);

        foreach ([null, '', '   '] as $invalidPassword) {
            config([
                'motolens.seed.admin_password' => $invalidPassword,
                'motolens.seed.user_password' => 'ValidDemoUser#2026!',
                'motolens.seed.allow_production_seeding' => false,
            ]);

            try {
                $this->seed(UserSeeder::class);
                $this->fail('UserSeeder seharusnya melempar RuntimeException saat DEMO_ADMIN_PASSWORD kosong atau null.');
            } catch (RuntimeException $e) {
                $this->assertStringContainsString('DEMO_ADMIN_PASSWORD', $e->getMessage());
            }

            $this->assertDatabaseMissing('users', ['email' => UserSeeder::ADMIN_EMAIL]);
            $this->assertDatabaseMissing('users', ['email' => UserSeeder::USER_EMAIL]);
        }
    }

    public function test_user_seeder_blocks_seeding_in_production_without_explicit_opt_in(): void
    {
        $this->seed(RolePermissionSeeder::class);

        $originalEnv = $this->app['env'];

        try {
            $this->app['env'] = 'production';

            foreach ([null, 'StrongProdDemo#2026!'] as $adminPassword) {
                config([
                    'motolens.seed.admin_password' => $adminPassword,
                    'motolens.seed.user_password' => 'StrongProdUser#2026!',
                    'motolens.seed.allow_production_seeding' => false,
                ]);

                try {
                    $this->artisan('db:seed', ['--class' => UserSeeder::class, '--force' => true]);
                    $this->fail('UserSeeder seharusnya diblokir di production tanpa opt-in eksplisit.');
                } catch (RuntimeException $e) {
                    $this->assertStringContainsString('production', strtolower($e->getMessage()));
                }

                $this->assertDatabaseMissing('users', ['email' => UserSeeder::ADMIN_EMAIL]);
                $this->assertDatabaseMissing('users', ['email' => UserSeeder::USER_EMAIL]);
            }
        } finally {
            $this->app['env'] = $originalEnv;
        }
    }

    public function test_database_seeder_in_production_never_creates_default_admin_account(): void
    {
        $originalEnv = $this->app['env'];

        try {
            $this->app['env'] = 'production';
            config([
                'motolens.seed.admin_password' => null,
                'motolens.seed.user_password' => null,
                'motolens.seed.allow_production_seeding' => false,
            ]);

            $this->artisan('db:seed', ['--class' => DatabaseSeeder::class, '--force' => true])
                ->assertSuccessful();

            $this->assertDatabaseMissing('users', ['email' => UserSeeder::ADMIN_EMAIL]);
            $this->assertDatabaseMissing('users', ['email' => UserSeeder::USER_EMAIL]);
            $this->assertSame(0, User::count());
            $this->assertTrue(Role::where('name', 'admin')->exists());
            $this->assertGreaterThan(0, MotorcycleModel::count());
        } finally {
            $this->app['env'] = $originalEnv;
        }
    }

    public function test_user_seeder_rejects_former_default_password_even_when_passed_explicitly(): void
    {
        $this->seed(RolePermissionSeeder::class);

        // Skenario 1: environment lokal/testing
        foreach (['Password123!', 'password123!'] as $forbidden) {
            config([
                'motolens.seed.admin_password' => $forbidden,
                'motolens.seed.user_password' => 'ValidDemoUser#2026!',
                'motolens.seed.allow_production_seeding' => false,
            ]);

            try {
                $this->seed(UserSeeder::class);
                $this->fail('UserSeeder seharusnya menolak password default lama.');
            } catch (RuntimeException $e) {
                $this->assertStringContainsString('DEMO_ADMIN_PASSWORD', $e->getMessage());
            }

            $this->assertDatabaseMissing('users', ['email' => UserSeeder::ADMIN_EMAIL]);
        }

        // Skenario 2: environment production dengan opt-in aktif
        $originalEnv = $this->app['env'];

        try {
            $this->app['env'] = 'production';
            config([
                'motolens.seed.admin_password' => 'Password123!',
                'motolens.seed.user_password' => 'ValidProdUser#2026!',
                'motolens.seed.allow_production_seeding' => true,
            ]);

            try {
                $this->artisan('db:seed', ['--class' => UserSeeder::class, '--force' => true]);
                $this->fail('UserSeeder seharusnya menolak password default lama di production opt-in.');
            } catch (RuntimeException $e) {
                $this->assertStringContainsString('DEMO_ADMIN_PASSWORD', $e->getMessage());
            }

            $this->assertDatabaseMissing('users', ['email' => UserSeeder::ADMIN_EMAIL]);
        } finally {
            $this->app['env'] = $originalEnv;
        }
    }

    public function test_local_demo_seeding_succeeds_with_explicit_environment_password(): void
    {
        Storage::fake('public');

        $explicitAdminPassword = 'LocalDemo#MotoLens2026!';
        $explicitUserPassword = 'LocalUser#MotoLens2026!';

        config([
            'motolens.seed.admin_password' => $explicitAdminPassword,
            'motolens.seed.user_password' => $explicitUserPassword,
            'motolens.seed.allow_production_seeding' => false,
        ]);

        $this->seed(DatabaseSeeder::class);

        $admin = User::where('email', UserSeeder::ADMIN_EMAIL)->first();
        $this->assertNotNull($admin);
        $this->assertTrue($admin->hasRole('admin'));
        $this->assertTrue(Hash::check($explicitAdminPassword, $admin->password));
        $this->assertFalse(Hash::check('Password123!', $admin->password));

        $demoUser = User::where('email', UserSeeder::USER_EMAIL)->first();
        $this->assertNotNull($demoUser);
        $this->assertTrue($demoUser->hasRole('user'));
        $this->assertTrue(Hash::check($explicitUserPassword, $demoUser->password));
        $this->assertFalse(Hash::check('Password123!', $demoUser->password));
    }

    public function test_production_opt_in_requires_explicit_strong_password(): void
    {
        $this->seed(RolePermissionSeeder::class);

        $originalEnv = $this->app['env'];

        try {
            $this->app['env'] = 'production';

            // Password terlalu pendek (< 12 karakter) ditolak di production opt-in
            config([
                'motolens.seed.admin_password' => 'Short#2026',
                'motolens.seed.user_password' => 'StrongProdUser#2026!',
                'motolens.seed.allow_production_seeding' => true,
            ]);

            try {
                $this->artisan('db:seed', ['--class' => UserSeeder::class, '--force' => true]);
                $this->fail('UserSeeder seharusnya menolak password < 12 karakter pada production opt-in.');
            } catch (RuntimeException $e) {
                $this->assertStringContainsString('12', $e->getMessage());
            }

            $this->assertDatabaseMissing('users', ['email' => UserSeeder::ADMIN_EMAIL]);

            // Password kuat (>= 12 karakter) diterima pada production opt-in
            $strongAdmin = 'ProdOptIn#MotoLens2026!';
            $strongUser = 'ProdUser#MotoLens2026!';

            config([
                'motolens.seed.admin_password' => $strongAdmin,
                'motolens.seed.user_password' => $strongUser,
                'motolens.seed.allow_production_seeding' => true,
            ]);

            $this->artisan('db:seed', ['--class' => UserSeeder::class, '--force' => true])
                ->assertSuccessful();

            $admin = User::where('email', UserSeeder::ADMIN_EMAIL)->first();
            $this->assertNotNull($admin);
            $this->assertTrue($admin->hasRole('admin'));
            $this->assertTrue(Hash::check($strongAdmin, $admin->password));
            $this->assertFalse(Hash::check('Password123!', $admin->password));
        } finally {
            $this->app['env'] = $originalEnv;
        }
    }
}
