<?php

namespace Tests\Feature\Phase3;

use App\Enums\InspectionStatus;
use App\Enums\ListingStatus;
use App\Enums\ModerationStatus;
use App\Enums\PriceLabel;
use App\Enums\SourceType;
use App\Enums\TaxStatus;
use App\Enums\VerificationStatus;
use App\Http\Controllers\Api\V1\AdminController;
use App\Models\Motorcycle;
use App\Models\MotorcycleInspection;
use App\Models\MotorcycleModel;
use App\Models\User;
use Database\Seeders\RolePermissionSeeder;
use Illuminate\Foundation\Testing\RefreshDatabase;
use Illuminate\Support\Facades\Cache;
use Illuminate\Support\Facades\Hash;
use Illuminate\Support\Facades\RateLimiter;
use Spatie\Activitylog\Models\Activity;
use Tests\TestCase;

class AdminApiTest extends TestCase
{
    use RefreshDatabase;

    protected User $admin;

    protected User $regularUser;

    protected MotorcycleModel $model;

    protected function setUp(): void
    {
        parent::setUp();
        $this->seed(RolePermissionSeeder::class);

        $this->admin = User::create([
            'name' => 'Admin Utama',
            'email' => 'admin_test@motolens.id',
            'password' => Hash::make('Password123!'),
            'phone_whatsapp' => '081234567831',
        ]);
        $this->admin->assignRole('admin');

        $this->regularUser = User::create([
            'name' => 'User Biasa',
            'email' => 'user_test@motolens.id',
            'password' => Hash::make('Password123!'),
            'phone_whatsapp' => '081234567832',
        ]);
        $this->regularUser->assignRole('user');

        $this->model = MotorcycleModel::create([
            'brand' => 'Yamaha',
            'model_name' => 'Aerox 155 Connected',
            'engine_cc' => 155,
            'category' => 'matic',
            'standard_price' => 28000000,
            'is_active' => true,
        ]);
    }

    public function test_non_admin_user_is_strictly_forbidden_from_admin_endpoints(): void
    {
        $userToken = $this->regularUser->createToken('user_token')->plainTextToken;

        $response = $this->withHeader('Authorization', "Bearer {$userToken}")
            ->getJson('/api/v1/admin/dashboard');

        $response->assertStatus(403)
            ->assertJsonPath('success', false);
    }

    public function test_admin_can_access_dashboard_overview_and_metrics(): void
    {
        Motorcycle::create([
            'user_id' => $this->regularUser->id,
            'motorcycle_model_id' => $this->model->id,
            'title' => 'Yamaha Aerox Approved',
            'year' => 2022,
            'odometer_km' => 10000,
            'tax_status' => TaxStatus::Active->value,
            'location_address' => 'Denpasar, Bali',
            'seller_price' => 24000000,
            'base_depreciated_price' => 25000000,
            'ml_predicted_price' => 24500000,
            'price_label' => PriceLabel::FairPrice->value,
            'condition_grade' => 'mulus',
            'status' => ListingStatus::Available->value,
            'moderation_status' => ModerationStatus::Approved->value,
        ]);

        $adminToken = $this->admin->createToken('admin_token')->plainTextToken;

        $response = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/dashboard');

        $response->assertStatus(200)
            ->assertJson([
                'success' => true,
                'message' => 'Data ringkasan dashboard admin berhasil diambil.',
            ])
            ->assertJsonStructure([
                'data' => [
                    'overview' => [
                        'total_listings',
                        'approved_listings',
                        'pending_moderation',
                        'total_catalog_value',
                    ],
                    'price_label_distribution',
                    'condition_grade_distribution',
                    'damage_detection_stats',
                ],
            ]);
    }

    public function test_admin_can_list_and_moderate_listing(): void
    {
        $motorcycle = Motorcycle::create([
            'user_id' => $this->regularUser->id,
            'motorcycle_model_id' => $this->model->id,
            'title' => 'Motor Pending Moderasi',
            'year' => 2022,
            'odometer_km' => 10000,
            'tax_status' => TaxStatus::Active->value,
            'location_address' => 'Denpasar, Bali',
            'seller_price' => 24000000,
            'base_depreciated_price' => 25000000,
            'ml_predicted_price' => 24500000,
            'status' => ListingStatus::Available->value,
            'moderation_status' => ModerationStatus::Pending->value,
        ]);

        $adminToken = $this->admin->createToken('admin_token')->plainTextToken;

        // List moderation
        $resList = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/motorcycles?moderation_status=pending');
        $resList->assertStatus(200)->assertJsonCount(1, 'data');

        // Approve listing
        $resApprove = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->patchJson("/api/v1/admin/motorcycles/{$motorcycle->id}/moderation", [
                'moderation_status' => 'approved',
            ]);

        $resApprove->assertStatus(200)
            ->assertJsonPath('data.moderation_status', 'approved');

        $this->assertSame(ModerationStatus::Approved, $motorcycle->fresh()->moderation_status);

        // Reject listing
        $rejectionReason = 'Foto plat nomor dan bodi samping tidak jelas.';
        $resReject = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->patchJson("/api/v1/admin/motorcycles/{$motorcycle->id}/moderation", [
                'moderation_status' => 'rejected',
                'rejection_reason' => $rejectionReason,
            ]);

        $resReject->assertStatus(200)
            ->assertJsonPath('data.moderation_status', 'rejected')
            ->assertJsonPath('data.rejection_reason', $rejectionReason);

        $freshRejected = $motorcycle->fresh();
        $this->assertSame(ModerationStatus::Rejected, $freshRejected->moderation_status);
        $this->assertSame($rejectionReason, $freshRejected->rejection_reason);

        // Re-approve clears rejection_reason
        $resReApprove = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->patchJson("/api/v1/admin/motorcycles/{$motorcycle->id}/moderation", [
                'moderation_status' => 'approved',
            ]);

        $resReApprove->assertStatus(200)
            ->assertJsonPath('data.moderation_status', 'approved')
            ->assertJsonPath('data.rejection_reason', null);

        $this->assertNull($motorcycle->fresh()->rejection_reason);
    }

    public function test_admin_can_crud_master_motorcycle_models(): void
    {
        $adminToken = $this->admin->createToken('admin_token')->plainTextToken;

        // Create
        $resCreate = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->postJson('/api/v1/admin/motorcycle-models', [
                'brand' => 'Kawasaki',
                'model_name' => 'Ninja ZX-25R',
                'engine_cc' => 250,
                'category' => 'sport',
                'standard_price' => 105000000,
                'price_source' => 'Kawasaki Bali Dealer OTR',
            ]);

        $resCreate->assertStatus(201)
            ->assertJsonPath('data.brand', 'Kawasaki')
            ->assertJsonPath('data.model_name', 'Ninja ZX-25R');

        $modelId = $resCreate->json('data.id');

        $this->app['auth']->forgetGuards();

        // Update
        $resUpdate = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->putJson("/api/v1/admin/motorcycle-models/{$modelId}", [
                'standard_price' => 108000000,
            ]);

        $resUpdate->assertStatus(200)
            ->assertJsonPath('data.standard_price', 108000000);

        $this->app['auth']->forgetGuards();

        // Delete
        $resDelete = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->deleteJson("/api/v1/admin/motorcycle-models/{$modelId}");

        $resDelete->assertStatus(200);

        $this->assertDatabaseMissing('motorcycle_models', ['id' => $modelId]);
    }

    public function test_admin_can_view_inspection_metrics(): void
    {
        $adminToken = $this->admin->createToken('admin_token')->plainTextToken;

        $response = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/inspections/metrics');

        $response->assertStatus(200)
            ->assertJsonStructure([
                'data' => [
                    'total_inspections',
                    'completed_inspections',
                    'failed_inspections',
                    'inference_time_ms' => ['average', 'min', 'max'],
                    'accuracy_metrics' => [
                        'average_confidence',
                        'detections_by_class' => ['scratch', 'dent', 'accident', 'total'],
                    ],
                ],
            ]);
    }

    public function test_admin_can_view_activity_logs_without_secret_leakage(): void
    {
        Activity::create([
            'log_name' => 'test_audit',
            'description' => 'User changed password',
            'causer_type' => User::class,
            'causer_id' => $this->regularUser->id,
            'properties' => [
                'password' => 'secret_password_123',
                'token' => 'plain_text_token_123',
                'action' => 'update_profile',
            ],
        ]);

        $adminToken = $this->admin->createToken('admin_token')->plainTextToken;

        $response = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/activity-logs?log_name=test_audit');

        $response->assertStatus(200)
            ->assertJsonCount(1, 'data');

        $props = $response->json('data.0.properties');
        $this->assertSame('[REDACTED]', $props['password']);
        $this->assertSame('[REDACTED]', $props['token']);
        $this->assertSame('update_profile', $props['action']);
    }

    public function test_admin_dashboard_and_metrics_are_cached_and_invalidated_when_inspection_changes(): void
    {
        Cache::flush();

        $adminToken = $this->admin->createToken('admin_token')->plainTextToken;

        $this->assertFalse(Cache::has(AdminController::CACHE_KEY_DASHBOARD));
        $this->assertFalse(Cache::has(AdminController::CACHE_KEY_INSPECTION_METRICS));

        // 1. Pembacaan pertama mengisi cache dashboard & metrik inspeksi
        $firstDashboard = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/dashboard');

        $firstDashboard->assertStatus(200)
            ->assertJsonPath('data.overview.total_inspections', 0)
            ->assertJsonPath('data.damage_detection_stats.total_scratches', 0);

        $firstMetrics = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/inspections/metrics');

        $firstMetrics->assertStatus(200)
            ->assertJsonPath('data.total_inspections', 0);

        $this->assertTrue(Cache::has(AdminController::CACHE_KEY_DASHBOARD));
        $this->assertTrue(Cache::has(AdminController::CACHE_KEY_INSPECTION_METRICS));

        // 2. Saat inspeksi baru dibuat, cache otomatis ter-invalidate (Cache::forget)
        $inspection = MotorcycleInspection::create([
            'user_id' => $this->regularUser->id,
            'model_name' => 'model_damage',
            'model_version' => 'optimized_v2',
            'confidence_threshold' => 0.35,
            'nms_iou_threshold' => 0.45,
            'source_type' => SourceType::AndroidCamera,
            'inspection_status' => InspectionStatus::Completed,
            'verification_status' => VerificationStatus::Submitted,
            'scratch_count' => 2,
            'dent_count' => 1,
            'accident_count' => 0,
            'total_damages_detected' => 3,
            'average_confidence' => 0.845,
            'inference_time_ms' => 142,
        ]);

        $this->assertFalse(Cache::has(AdminController::CACHE_KEY_DASHBOARD));
        $this->assertFalse(Cache::has(AdminController::CACHE_KEY_INSPECTION_METRICS));

        // 3. Pembacaan berikutnya memuat data terbaru dan mengisi ulang cache
        $secondDashboard = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/dashboard');

        $secondDashboard->assertStatus(200)
            ->assertJsonPath('data.overview.total_inspections', 1)
            ->assertJsonPath('data.damage_detection_stats.total_scratches', 2)
            ->assertJsonPath('data.damage_detection_stats.total_dents', 1);

        $this->assertTrue(Cache::has(AdminController::CACHE_KEY_DASHBOARD));

        // 4. Saat data inspeksi diubah atau dihapus, cache kembali ter-invalidate
        $inspection->update(['scratch_count' => 4, 'total_damages_detected' => 5]);
        $this->assertFalse(Cache::has(AdminController::CACHE_KEY_DASHBOARD));

        $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/dashboard')
            ->assertStatus(200)
            ->assertJsonPath('data.damage_detection_stats.total_scratches', 4);

        $this->assertTrue(Cache::has(AdminController::CACHE_KEY_DASHBOARD));

        $inspection->delete();
        $this->assertFalse(Cache::has(AdminController::CACHE_KEY_DASHBOARD));
    }

    public function test_rate_limiter_throttles_auth_and_inspection_endpoints_with_429(): void
    {
        RateLimiter::clear('auth');

        // 1. Uji throttle:auth (maksimal 5 request per menit per IP)
        for ($i = 1; $i <= 5; $i++) {
            $res = $this->postJson('/api/v1/auth/login', [
                'email' => 'user_test@motolens.id',
                'password' => 'WrongPassword123!',
            ]);
            $this->assertNotEquals(429, $res->status());
        }

        $throttledAuth = $this->postJson('/api/v1/auth/login', [
            'email' => 'user_test@motolens.id',
            'password' => 'WrongPassword123!',
        ]);
        $throttledAuth->assertStatus(429)
            ->assertJsonPath('success', false);

        // 2. Uji throttle:inspect (maksimal 10 request per menit per user ID)
        $userToken = $this->regularUser->createToken('throttle_inspect_token')->plainTextToken;

        for ($i = 1; $i <= 10; $i++) {
            $res = $this->withHeader('Authorization', "Bearer {$userToken}")
                ->postJson('/api/v1/motorcycles/inspect', []);
            // 422 Unprocessable Entity karena payload kosong, tetapi masih diizinkan oleh throttle
            $res->assertStatus(422);
        }

        $throttledInspect = $this->withHeader('Authorization', "Bearer {$userToken}")
            ->postJson('/api/v1/motorcycles/inspect', []);

        $throttledInspect->assertStatus(429)
            ->assertJsonPath('success', false);
    }

    public function test_dashboard_pending_moderation_count_matches_moderation_queue_total(): void
    {
        Cache::flush();

        // Buat 5 pending, 3 approved, 1 rejected, dan 1 soft-deleted pending
        $pendingMotorcycles = [];
        for ($i = 1; $i <= 5; $i++) {
            $pendingMotorcycles[] = Motorcycle::create([
                'user_id' => $this->regularUser->id,
                'motorcycle_model_id' => $this->model->id,
                'title' => "Unit Pending #{$i}",
                'year' => 2023,
                'odometer_km' => 5000 * $i,
                'tax_status' => TaxStatus::Active->value,
                'location_address' => 'Denpasar, Bali',
                'seller_price' => 23000000,
                'base_depreciated_price' => 24000000,
                'ml_predicted_price' => 23500000,
                'status' => ListingStatus::Available->value,
                'moderation_status' => ModerationStatus::Pending->value,
            ]);
        }

        for ($i = 1; $i <= 3; $i++) {
            Motorcycle::create([
                'user_id' => $this->regularUser->id,
                'motorcycle_model_id' => $this->model->id,
                'title' => "Unit Approved #{$i}",
                'year' => 2023,
                'odometer_km' => 8000,
                'tax_status' => TaxStatus::Active->value,
                'location_address' => 'Badung, Bali',
                'seller_price' => 24000000,
                'base_depreciated_price' => 24500000,
                'ml_predicted_price' => 24000000,
                'status' => ListingStatus::Available->value,
                'moderation_status' => ModerationStatus::Approved->value,
            ]);
        }

        $deletedPending = Motorcycle::create([
            'user_id' => $this->regularUser->id,
            'motorcycle_model_id' => $this->model->id,
            'title' => 'Unit Pending Diarsipkan',
            'year' => 2022,
            'odometer_km' => 12000,
            'tax_status' => TaxStatus::Active->value,
            'location_address' => 'Gianyar, Bali',
            'seller_price' => 22000000,
            'base_depreciated_price' => 23000000,
            'ml_predicted_price' => 22500000,
            'status' => ListingStatus::Available->value,
            'moderation_status' => ModerationStatus::Pending->value,
        ]);
        $deletedPending->delete();

        $adminToken = $this->admin->createToken('admin_sync_token')->plainTextToken;

        // 1. Sebelum moderasi: dashboard.overview.pending_moderation harus sama persis dengan meta.total pending
        $dashRes = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/dashboard');
        $queueRes = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/motorcycles?moderation_status=pending&per_page=2');

        $dashRes->assertStatus(200);
        $queueRes->assertStatus(200);

        $dashboardPending = $dashRes->json('data.overview.pending_moderation');
        $queueTotal = $queueRes->json('meta.total');

        $this->assertSame(5, $dashboardPending);
        $this->assertSame($dashboardPending, $queueTotal);

        // 2. Setelah 1 unit disetujui, cache dashboard otomatis ter-invalidate dan kedua angka turun ke 4
        $target = $pendingMotorcycles[0];
        $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->patchJson("/api/v1/admin/motorcycles/{$target->id}/moderation", [
                'moderation_status' => 'approved',
            ])
            ->assertStatus(200);

        $dashAfter = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/dashboard');
        $queueAfter = $this->withHeader('Authorization', "Bearer {$adminToken}")
            ->getJson('/api/v1/admin/motorcycles?moderation_status=pending&per_page=2');

        $this->assertSame(4, $dashAfter->json('data.overview.pending_moderation'));
        $this->assertSame(4, $queueAfter->json('meta.total'));
    }
}
