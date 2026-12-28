<?php

namespace Database\Seeders;

use App\Models\User;
use Illuminate\Database\Seeder;
use Illuminate\Support\Facades\Hash;
use RuntimeException;

/**
 * Akun demo (PRD Bab 11.5 & 14.2). Password WAJIB disetel eksplisit melalui
 * environment/config (`DEMO_ADMIN_PASSWORD` & `DEMO_USER_PASSWORD`) tanpa fallback default.
 * Di `APP_ENV=production`, seeder ini menolak berjalan kecuali opt-in eksplisit
 * (`MOTOLENS_ALLOW_PRODUCTION_DEMO_SEED=true`) aktif bersama password kuat (>= 12 karakter).
 */
class UserSeeder extends Seeder
{
    public const ADMIN_EMAIL = 'admin@motolens.id';

    public const USER_EMAIL = 'user@motolens.id';

    public const PRODUCTION_MIN_PASSWORD_LENGTH = 12;

    /** Penjual/pembeli demo tambahan (role user) untuk variasi kepemilikan listing. */
    public const EXTRA_USERS = [
        ['email' => 'made.wirawan@motolens.id', 'name' => 'Made Wirawan', 'phone' => '081200000001'],
        ['email' => 'putu.lestari@motolens.id', 'name' => 'Putu Ayu Lestari', 'phone' => '081200000002'],
        ['email' => 'komang.suryawan@motolens.id', 'name' => 'Komang Suryawan', 'phone' => '081200000003'],
        ['email' => 'nyoman.dharma@motolens.id', 'name' => 'Nyoman Dharma', 'phone' => '081200000004'],
        ['email' => 'ketut.arimbawa@motolens.id', 'name' => 'Ketut Arimbawa', 'phone' => '081200000005'],
    ];

    /**
     * SHA-256 digest dari password default lama (exact & lowercase) agar tidak
     * pernah diterima lagi meski disetel secara eksplisit di environment.
     *
     * @var list<string>
     */
    private const FORBIDDEN_PASSWORD_SHA256 = [
        'a109e36947ad56de1dca1cc49f0ef8ac9ad9a7b1aa0df41fb3c4cb73c1ff01ea',
        '5751a44782594819e4cb8aa27c2c9d87a420af82bc6a5a05bc7f19c3bb00452b',
    ];

    public function run(): void
    {
        $isProduction = app()->isProduction();
        $allowProductionSeeding = config('motolens.seed.allow_production_seeding', false) === true;

        if ($isProduction && ! $allowProductionSeeding) {
            throw new RuntimeException(
                'UserSeeder diblokir di environment production. '
                .'Aktifkan MOTOLENS_ALLOW_PRODUCTION_DEMO_SEED=true secara eksplisit bersama password kuat jika memang diperlukan.'
            );
        }

        $adminPassword = $this->resolveValidatedPassword(
            config('motolens.seed.admin_password'),
            'DEMO_ADMIN_PASSWORD',
            $isProduction
        );
        $userPassword = $this->resolveValidatedPassword(
            config('motolens.seed.user_password'),
            'DEMO_USER_PASSWORD',
            $isProduction
        );

        $admin = User::firstOrCreate(
            ['email' => self::ADMIN_EMAIL],
            ['name' => 'Admin MotoLens', 'password' => Hash::make($adminPassword), 'phone_whatsapp' => '081236009999', 'email_verified_at' => now()],
        );
        if (! $admin->phone_whatsapp) {
            $admin->update(['phone_whatsapp' => '081236009999']);
        }
        $admin->syncRoles(['admin']);

        $demo = User::firstOrCreate(
            ['email' => self::USER_EMAIL],
            ['name' => 'Demo User', 'password' => Hash::make($userPassword), 'phone_whatsapp' => '081200000000', 'email_verified_at' => now()],
        );
        if (! $demo->phone_whatsapp) {
            $demo->update(['phone_whatsapp' => '081200000000']);
        }
        $demo->syncRoles(['user']);

        foreach (self::EXTRA_USERS as $row) {
            $user = User::firstOrCreate(
                ['email' => $row['email']],
                ['name' => $row['name'], 'password' => Hash::make($userPassword), 'phone_whatsapp' => $row['phone'], 'email_verified_at' => now()],
            );
            $user->syncRoles(['user']);
        }
    }

    private function resolveValidatedPassword(mixed $value, string $envKey, bool $isProduction): string
    {
        if (! is_string($value) || trim($value) === '') {
            throw new RuntimeException(
                "{$envKey} wajib disetel secara eksplisit sebelum menjalankan UserSeeder."
            );
        }

        $trimmed = trim($value);
        $exactHash = hash('sha256', $value);
        $normalizedHash = hash('sha256', strtolower($trimmed));

        if (in_array($exactHash, self::FORBIDDEN_PASSWORD_SHA256, true) || in_array($normalizedHash, self::FORBIDDEN_PASSWORD_SHA256, true)) {
            throw new RuntimeException(
                "{$envKey} tidak boleh menggunakan password default lama yang tidak aman."
            );
        }

        if ($isProduction && mb_strlen($trimmed) < self::PRODUCTION_MIN_PASSWORD_LENGTH) {
            throw new RuntimeException(
                "{$envKey} pada mode opt-in production wajib memiliki panjang minimal "
                .self::PRODUCTION_MIN_PASSWORD_LENGTH.' karakter non-whitespace.'
            );
        }

        return $value;
    }
}
