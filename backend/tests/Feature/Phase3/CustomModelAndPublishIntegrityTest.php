<?php

namespace Tests\Feature\Phase3;

use App\Models\MotorcycleModel;
use App\Models\User;
use Database\Seeders\RolePermissionSeeder;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Http\UploadedFile;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\Hash;
use Tests\TestCase;

class CustomModelAndPublishIntegrityTest extends TestCase
{
    use RefreshDatabase;

    protected User $seller;

    protected User $admin;

    protected MotorcycleModel $hondaBeat;

    protected MotorcycleModel $hondaGenio;

    protected function setUp(): void
    {
        parent::setUp();
        $this->seed(RolePermissionSeeder::class);

        $this->seller = User::create([
            'name' => 'Android Seller',
            'email' => 'android_seller@motolens.id',
            'password' => Hash::make('Password123!'),
            'phone_whatsapp' => '081234567891',
        ]);
        $this->seller->assignRole('user');

        $this->admin = User::create([
            'name' => 'Admin Moderator',
            'email' => 'admin_mod@motolens.id',
            'password' => Hash::make('Password123!'),
            'phone_whatsapp' => '081234567892',
        ]);
        $this->admin->assignRole('admin');

        // Seed Beat pertama agar memiliki ID lebih kecil (menguji anti-fallback ke Beat)
        $this->hondaBeat = MotorcycleModel::create([
            'brand' => 'Honda',
            'model_name' => 'Beat',
            'engine_cc' => 110,
            'category' => 'matic',
            'standard_price' => 18500000,
            'is_active' => true,
        ]);

        $this->hondaGenio = MotorcycleModel::create([
            'brand' => 'Honda',
            'model_name' => 'Genio',
            'engine_cc' => 110,
            'category' => 'matic',
            'standard_price' => 20000000,
            'is_active' => true,
        ]);
    }

    public function test_honda_genio_inspection_and_publish_appears_as_honda_genio_not_honda_beat_in_admin_moderation(): void
    {
        $sellerToken = $this->seller->createToken('seller_genio')->plainTextToken;
        $adminToken = $this->admin->createToken('admin_genio')->plainTextToken;

        // 1. Inspeksi memilih Honda Genio
        $inspectRes = $this->withHeader('Authorization', "Bearer {$sellerToken}")
            ->post('/api/v1/motorcycles/inspect', [
                'photo' => UploadedFile::fake()->image('genio.jpg', 640, 640),
                'motorcycle_model_id' => $this->hondaGenio->id,
                'year' => 2023,
                'odometer_km' => 12000,
                'tax_status' => 'active',
                'seller_price' => 16500000,
                'source_type' => 'android_camera',
                'latitude' => -8.6705,
                'longitude' => 115.2126,
            ]);

        $inspectRes->assertStatus(201)
            ->assertJsonPath('data.motorcycle_model_id', $this->hondaGenio->id)
            ->assertJsonPath('data.brand', 'Honda')
            ->assertJsonPath('data.vehicle_model_name', 'Genio')
            ->assertJsonPath('data.is_custom_model', false);

        $inspectionId = $inspectRes->json('data.id');

        // 2. Terbitkan listing (tanpa mengirim motorcycle_model_id sekalipun, harus tetap mewarisi Honda Genio)
        $publishRes = $this->withHeader('Authorization', "Bearer {$sellerToken}")
            ->postJson('/api/v1/motorcycles', [
                'inspection_id' => $inspectionId,
                'title' => 'Honda Genio 2023 Mulus Denpasar',
                'description' => 'Unit asli Honda Genio',
                'seller_price' => 16500000,
                'location_address' => 'Denpasar Barat, Bali',
            ]);

        $publishRes->assertStatus(201)
            ->assertJsonPath('data.motorcycle_model_id', $this->hondaGenio->id)
            ->assertJsonPath('data.brand', 'Honda')
            ->assertJsonPath('data.model_name', 'Genio')
            ->assertJsonPath('data.moderation_status', 'pending');

        $motorcycleId = $publishRes->json('data.id');

        $this->assertDatabaseHas('motorcycles', [
            'id' => $motorcycleId,
            'motorcycle_model_id' => $this->hondaGenio->id,
        ]);

        // 3. Verifikasi di endpoint moderasi admin `/api/v1/admin/motorcycles`
        $this->app['auth']->forgetGuards();

        $adminModRes = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/motorcycles?moderation_status=pending');

        $adminModRes->assertStatus(200)
            ->assertJsonPath('data.0.id', $motorcycleId)
            ->assertJsonPath('data.0.motorcycle_model_id', $this->hondaGenio->id)
            ->assertJsonPath('data.0.brand', 'Honda')
            ->assertJsonPath('data.0.model_name', 'Genio');

        $this->assertNotSame('Beat', $adminModRes->json('data.0.model_name'));
    }

    public function test_custom_free_text_brand_and_model_can_be_inspected_published_and_viewed_on_admin_and_public(): void
    {
        Cache::flush();

        $sellerToken = $this->seller->createToken('seller_custom')->plainTextToken;
        $adminToken = $this->admin->createToken('admin_custom')->plainTextToken;

        // 1. Inspeksi dengan ketikan bebas (tidak ada di tabel motorcycle_models)
        $inspectRes = $this->withHeader('Authorization', "Bearer {$sellerToken}")
            ->post('/api/v1/motorcycles/inspect', [
                'photo' => UploadedFile::fake()->image('polytron.jpg', 640, 640),
                'brand' => 'Polytron',
                'model' => 'Fox-R Electric',
                'year' => 2024,
                'odometer_km' => 4500,
                'tax_status' => 'active',
                'seller_price' => 15500000,
                'source_type' => 'android_camera',
                'latitude' => -8.6500,
                'longitude' => 115.2167,
            ]);

        $inspectRes->assertStatus(201)
            ->assertJsonPath('data.motorcycle_model_id', null)
            ->assertJsonPath('data.brand', 'Polytron')
            ->assertJsonPath('data.vehicle_model_name', 'Fox-R Electric')
            ->assertJsonPath('data.is_custom_model', true);

        $this->assertGreaterThan(0, (int) $inspectRes->json('data.ml_predicted_price'));

        $inspectionId = $inspectRes->json('data.id');

        // 2. Terbitkan listing kustom
        $publishRes = $this->withHeader('Authorization', "Bearer {$sellerToken}")
            ->postJson('/api/v1/motorcycles', [
                'inspection_id' => $inspectionId,
                'brand' => 'Polytron',
                'model' => 'Fox-R Electric',
                'title' => 'Polytron Fox-R Electric 2024 Bali',
                'description' => 'Motor listrik terawat',
                'seller_price' => 15500000,
                'location_address' => 'Badung, Bali',
            ]);

        $publishRes->assertStatus(201)
            ->assertJsonPath('data.motorcycle_model_id', null)
            ->assertJsonPath('data.brand', 'Polytron')
            ->assertJsonPath('data.model_name', 'Fox-R Electric')
            ->assertJsonPath('data.is_custom_model', true);

        $motorcycleId = $publishRes->json('data.id');

        $this->assertDatabaseHas('motorcycles', [
            'id' => $motorcycleId,
            'motorcycle_model_id' => null,
            'custom_brand' => 'Polytron',
            'custom_model_name' => 'Fox-R Electric',
        ]);

        // 3. Verifikasi tampil sesuai teks input pada antrean moderasi admin
        $this->app['auth']->forgetGuards();

        $adminModRes = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/motorcycles?moderation_status=pending');

        $adminModRes->assertStatus(200)
            ->assertJsonPath('data.0.id', $motorcycleId)
            ->assertJsonPath('data.0.brand', 'Polytron')
            ->assertJsonPath('data.0.model_name', 'Fox-R Electric')
            ->assertJsonPath('data.0.is_custom_model', true);

        // 4. Approve listing oleh admin -> verifikasi tampil di katalog publik & detail motor
        $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->patchJson("/api/v1/admin/motorcycles/{$motorcycleId}/moderation", [
                'moderation_status' => 'approved',
            ])
            ->assertStatus(200)
            ->assertJsonPath('data.brand', 'Polytron')
            ->assertJsonPath('data.model_name', 'Fox-R Electric');

        $publicListRes = $this->getJson('/api/v1/motorcycles?brand=Polytron');
        $publicListRes->assertStatus(200)
            ->assertJsonCount(1, 'data')
            ->assertJsonPath('data.0.id', $motorcycleId)
            ->assertJsonPath('data.0.brand', 'Polytron')
            ->assertJsonPath('data.0.model_name', 'Fox-R Electric')
            ->assertJsonPath('data.0.is_custom_model', true);

        $publicDetailRes = $this->getJson("/api/v1/motorcycles/{$motorcycleId}");
        $publicDetailRes->assertStatus(200)
            ->assertJsonPath('data.brand', 'Polytron')
            ->assertJsonPath('data.model_name', 'Fox-R Electric')
            ->assertJsonPath('data.is_custom_model', true);
    }

    public function test_free_text_input_matching_master_model_case_insensitively_binds_master_id(): void
    {
        $sellerToken = $this->seller->createToken('seller_match')->plainTextToken;

        $inspectRes = $this->withHeader('Authorization', "Bearer {$sellerToken}")
            ->post('/api/v1/motorcycles/inspect', [
                'photo' => UploadedFile::fake()->image('genio_ci.jpg', 640, 640),
                'brand' => '  honda ',
                'model' => 'genio ',
                'year' => 2023,
                'odometer_km' => 9000,
                'tax_status' => 'active',
                'source_type' => 'android_camera',
            ]);

        $inspectRes->assertStatus(201)
            ->assertJsonPath('data.motorcycle_model_id', $this->hondaGenio->id)
            ->assertJsonPath('data.brand', 'Honda')
            ->assertJsonPath('data.vehicle_model_name', 'Genio')
            ->assertJsonPath('data.is_custom_model', false);
    }
}
