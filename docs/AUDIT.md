# Panduan Audit & Akun Uji — MotoLens (`Audit 496`)

Dokumen ini menjadi referensi kanonik untuk prasyarat Gate G0 (`boot`, `seed_accounts`, `prd`, `manifest`) pada ekosistem web MotoLens (`backend/` Laravel + `frontend/` Next.js).

---

## 1. Boot Satu Perintah (`docker compose`)

Dari root repositori (checkout bersih tanpa langkah manual):

```bash
docker compose up -d --build
```

Seluruh service memiliki `healthcheck` dan otomatis menjalankan `php artisan migrate --force` serta `php artisan db:seed --force` (idempoten) di dalam `backend/docker/entrypoint.sh`:

| Service | Port / URL | Health Check |
| :--- | :--- | :--- |
| `postgres` | Internal `5432` | `pg_isready -U postgres -d motolens` |
| `redis` | Internal `6379` | `redis-cli ping` |
| `backend` | `http://localhost:8000` | `GET http://localhost:8000/api/v1/health` (HTTP `200`) |
| `frontend` | `http://localhost:3000` | `GET http://localhost:3000` (HTTP `< 500`) |

Verifikasi status seluruh service:

```bash
docker compose ps
```

---

## 2. Akun Uji per Role (`seed_accounts`)

Password seluruh akun uji dibaca dari variabel lingkungan **`SEED_PASSWORD`** pada `.env.example` (nilai default audit/dev: `MotoLensAudit2026!`, tanpa password hardcode di kode PHP).

| Role | Email | Password | Hak Akses / Ruang Lingkup |
| :--- | :--- | :--- | :--- |
| `admin` | `admin@motolens.id` | `${SEED_PASSWORD}` (lihat `.env.example`) | Dashboard admin, moderasi listing, moderasi laporan, review feedback AI, audit activity logs, CRUD model referensi motor (`/api/v1/admin/*`) |
| `user` | `user@motolens.id` | `${SEED_PASSWORD}` (lihat `.env.example`) | Inspeksi AI YOLOv8, publikasi & manajemen garasi sendiri, booking survei/inquiry, favorit, notifikasi, pelaporan listing |

*(Seeder juga menyediakan akun penjual/pembeli demo tambahan ber-role `user`: `made.wirawan@motolens.id`, `putu.lestari@motolens.id`, `komang.suryawan@motolens.id`, `nyoman.dharma@motolens.id`, `ketut.arimbawa@motolens.id` dengan password `${SEED_PASSWORD}`.)*

---

## 3. Endpoint Autentikasi & Verifikasi Cepat

- **Login:** `POST http://localhost:8000/api/v1/auth/login`
  ```json
  {
    "email": "admin@motolens.id",
    "password": "<SEED_PASSWORD dari .env.example>"
  }
  ```
- **Profil Aktif:** `GET http://localhost:8000/api/v1/auth/me` (Header `Authorization: Bearer <token>`)
- **Logout:** `POST http://localhost:8000/api/v1/auth/logout` (Header `Authorization: Bearer <token>`)
- **Health Check:** `GET http://localhost:8000/api/v1/health`

---

## 4. Dokumen & Manifest Terkait

- **PRD & Acceptance Criteria (`AC-01` s.d. `AC-12`):** `docs/PRD.md`
- **Manifest Audit:** `audit.yml`
- **Template Environment:** `.env.example` dan `backend/.env.example`
