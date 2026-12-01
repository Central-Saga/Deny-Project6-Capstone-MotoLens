'use client';

import React, { useCallback, useEffect, useState } from 'react';
import Link from 'next/link';
import {
  Search,
  SlidersHorizontal,
  RotateCcw,
  ChevronLeft,
  ChevronRight,
  Plus,
} from 'lucide-react';
import type {
  CatalogFilterParams,
  MotorcycleListItem,
  MotorcycleModelRef,
} from '@/types/motorcycle';
import { motorcycleService } from '@/services/motorcycleService';
import { MotorcycleCard } from '@/components/features/MotorcycleCard';
import {
  EmptyState,
  ErrorState,
  SkeletonCard,
} from '@/components/shared/StateFeedback';

const BRANDS = ['Honda', 'Yamaha', 'Kawasaki', 'Suzuki', 'Vespa'];
const BALI_LOCATIONS = [
  'Denpasar',
  'Badung',
  'Kuta',
  'Canggu',
  'Ubud',
  'Gianyar',
  'Tabanan',
  'Jimbaran',
  'Sanur',
];

interface CatalogBrowserProps {
  inMemberWorkspace?: boolean;
}

export function CatalogBrowser({
  inMemberWorkspace = false,
}: CatalogBrowserProps) {
  const [motorcycles, setMotorcycles] = useState<MotorcycleListItem[]>([]);
  const [models, setModels] = useState<MotorcycleModelRef[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);

  // Filter & Pagination states
  const [search, setSearch] = useState('');
  const [brand, setBrand] = useState('');
  const [modelName, setModelName] = useState('');
  const [year, setYear] = useState('');
  const [minPrice, setMinPrice] = useState('');
  const [maxPrice, setMaxPrice] = useState('');
  const [priceLabel, setPriceLabel] = useState('');
  const [conditionGrade, setConditionGrade] = useState('');
  const [location, setLocation] = useState('');
  const [sort, setSort] = useState<'newest' | 'price_asc' | 'price_desc'>(
    'newest'
  );
  const [page, setPage] = useState<number>(1);
  const [meta, setMeta] = useState<{
    current_page: number;
    last_page: number;
    total: number;
  }>({ current_page: 1, last_page: 1, total: 0 });
  const [showFilters, setShowFilters] = useState<boolean>(false);

  useEffect(() => {
    motorcycleService
      .getModels()
      .then((res) => setModels(res.data || []))
      .catch(() => {});
  }, []);

  const fetchCatalog = useCallback(
    async (targetPage: number = page) => {
      setLoading(true);
      setError(null);
      try {
        const params: CatalogFilterParams = {
          search: search.trim() || undefined,
          brand: brand || undefined,
          model: modelName || undefined,
          year: year || undefined,
          min_price: minPrice || undefined,
          max_price: maxPrice || undefined,
          price_label: priceLabel || undefined,
          condition_grade: conditionGrade || undefined,
          location: location || undefined,
          sort,
          page: targetPage,
          per_page: 12,
        };

        const res = await motorcycleService.getCatalog(params);
        setMotorcycles(res.data || []);
        setMeta({
          current_page: Number(res.meta?.current_page ?? 1),
          last_page: Number(res.meta?.last_page ?? 1),
          total: Number(res.meta?.total ?? (res.data?.length || 0)),
        });
      } catch (err) {
        setError(
          err instanceof Error
            ? err.message
            : 'Gagal memuat katalog motor bekas.'
        );
      } finally {
        setLoading(false);
      }
    },
    [
      search,
      brand,
      modelName,
      year,
      minPrice,
      maxPrice,
      priceLabel,
      conditionGrade,
      location,
      sort,
      page,
    ]
  );

  useEffect(() => {
    fetchCatalog(page);
  }, [fetchCatalog, page]);

  const handleResetFilters = () => {
    setSearch('');
    setBrand('');
    setModelName('');
    setYear('');
    setMinPrice('');
    setMaxPrice('');
    setPriceLabel('');
    setConditionGrade('');
    setLocation('');
    setSort('newest');
    setPage(1);
  };

  const filteredModels = brand
    ? models.filter((m) => m.brand.toLowerCase() === brand.toLowerCase())
    : models;

  const detailBasePath = inMemberWorkspace
    ? '/garasi-saya/motor'
    : '/motorcycles';

  const gridClassName = inMemberWorkspace
    ? 'grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-5'
    : 'grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-6';

  return (
    <section
      className={
        inMemberWorkspace
          ? 'space-y-6 pb-20'
          : 'max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 pt-14 space-y-6'
      }
    >
      {/* Section Title & Brand Quick Filter Tabs */}
      <div className="flex flex-col xl:flex-row xl:items-end justify-between gap-4 border-b border-zinc-200 pb-5">
        <div className="space-y-1">
          <span className="text-xs font-black uppercase tracking-widest text-red-600 block">
            {inMemberWorkspace
              ? 'Showroom Member Terverifikasi AI'
              : 'Showroom Katalog Terverifikasi AI'}
          </span>
          <h2 className="text-2xl sm:text-3xl font-black text-zinc-900 tracking-tight">
            {inMemberWorkspace
              ? 'Katalog Showroom Motor Bekas'
              : 'Most Featured Motorcycles'}
          </h2>
          <p className="text-xs sm:text-sm text-zinc-600">
            Pilih unit motor bekas berkualitas dengan sertifikat inspeksi AI dan
            indikator harga objektif.
          </p>
        </div>

        {/* Quick Brand Pills & Member CTA */}
        <div className="flex flex-wrap items-center gap-2">
          <div className="flex items-center gap-1.5 overflow-x-auto pb-1">
            <button
              type="button"
              onClick={() => {
                setBrand('');
                setModelName('');
                setPage(1);
              }}
              className={`px-3.5 py-2 rounded-xl text-xs font-extrabold uppercase tracking-wider transition shrink-0 ${
                brand === ''
                  ? 'bg-red-600 text-white shadow-sm shadow-red-600/30'
                  : 'bg-white text-zinc-700 border border-zinc-200 hover:border-red-400'
              }`}
            >
              Semua
            </button>
            {BRANDS.map((b) => (
              <button
                key={b}
                type="button"
                onClick={() => {
                  setBrand(b);
                  setModelName('');
                  setPage(1);
                }}
                className={`px-3.5 py-2 rounded-xl text-xs font-extrabold uppercase tracking-wider transition shrink-0 ${
                  brand === b
                    ? 'bg-red-600 text-white shadow-sm shadow-red-600/30'
                    : 'bg-white text-zinc-700 border border-zinc-200 hover:border-red-400'
                }`}
              >
                {b}
              </button>
            ))}
          </div>

          {inMemberWorkspace && (
            <Link
              href="/garasi-saya/tambah"
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-zinc-950 hover:bg-red-600 text-white text-xs font-extrabold transition shrink-0"
            >
              <Plus className="w-3.5 h-3.5" />
              <span>Jual Motor</span>
            </Link>
          )}
        </div>
      </div>

      {/* Search & Filter Control Box */}
      <div className="bg-white rounded-2xl border border-zinc-200/90 p-4 shadow-xs space-y-4">
        <div className="flex flex-col md:flex-row items-stretch md:items-center justify-between gap-3">
          {/* Search Input */}
          <div className="relative flex-1">
            <Search className="w-4 h-4 text-zinc-400 absolute left-3.5 top-3" />
            <input
              type="text"
              value={search}
              onChange={(e) => {
                setSearch(e.target.value);
                setPage(1);
              }}
              placeholder="Cari motor impian (contoh: PCX 160, NMAX, Vario, Vespa, Denpasar)..."
              className="w-full pl-10 pr-4 py-2.5 rounded-xl border border-zinc-300 text-sm focus:outline-none focus:ring-2 focus:ring-red-600"
            />
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => setShowFilters(!showFilters)}
              className={`inline-flex items-center gap-2 px-4 py-2.5 rounded-xl border text-xs font-extrabold transition ${
                showFilters
                  ? 'bg-zinc-950 text-white border-zinc-950'
                  : 'bg-white text-zinc-800 border-zinc-300 hover:bg-zinc-50'
              }`}
            >
              <SlidersHorizontal className="w-4 h-4 text-red-500" />
              <span>
                {showFilters ? 'Tutup Filter Detail' : 'Filter Spesifikasi'}
              </span>
            </button>

            <select
              aria-label="Urutkan katalog"
              value={sort}
              onChange={(e) => {
                setSort(
                  e.target.value as 'newest' | 'price_asc' | 'price_desc'
                );
                setPage(1);
              }}
              className="px-3.5 py-2.5 rounded-xl border border-zinc-300 text-xs font-bold text-zinc-800 bg-white focus:outline-none focus:ring-2 focus:ring-red-600"
            >
              <option value="newest">Terbaru Ditambahkan</option>
              <option value="price_asc">Harga Terendah → Tertinggi</option>
              <option value="price_desc">Harga Tertinggi → Terendah</option>
            </select>

            <button
              type="button"
              onClick={handleResetFilters}
              className="inline-flex items-center gap-1.5 px-3.5 py-2.5 rounded-xl text-xs font-bold text-zinc-600 hover:text-red-600 hover:bg-red-50 transition"
              title="Reset semua filter"
            >
              <RotateCcw className="w-3.5 h-3.5" />
              <span>Reset</span>
            </button>
          </div>
        </div>

        {/* Comprehensive Filter Grid */}
        {showFilters && (
          <div className="pt-4 border-t border-zinc-100 grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-3">
            {/* Brand */}
            <div>
              <label className="block text-[11px] font-bold text-zinc-600 mb-1">
                Merek Motor
              </label>
              <select
                value={brand}
                onChange={(e) => {
                  setBrand(e.target.value);
                  setModelName('');
                  setPage(1);
                }}
                className="w-full px-3 py-2 rounded-xl border border-zinc-300 text-xs bg-white"
              >
                <option value="">Semua Merek</option>
                {BRANDS.map((b) => (
                  <option key={b} value={b}>
                    {b}
                  </option>
                ))}
              </select>
            </div>

            {/* Model */}
            <div>
              <label className="block text-[11px] font-bold text-zinc-600 mb-1">
                Model Referensi
              </label>
              <select
                value={modelName}
                onChange={(e) => {
                  setModelName(e.target.value);
                  setPage(1);
                }}
                className="w-full px-3 py-2 rounded-xl border border-zinc-300 text-xs bg-white"
              >
                <option value="">Semua Model</option>
                {filteredModels.map((m) => (
                  <option key={m.id} value={m.model_name}>
                    {m.brand} {m.model_name}
                  </option>
                ))}
              </select>
            </div>

            {/* Price Label */}
            <div>
              <label className="block text-[11px] font-bold text-zinc-600 mb-1">
                Indikator Harga AI
              </label>
              <select
                value={priceLabel}
                onChange={(e) => {
                  setPriceLabel(e.target.value);
                  setPage(1);
                }}
                className="w-full px-3 py-2 rounded-xl border border-zinc-300 text-xs bg-white"
              >
                <option value="">Semua Label Harga</option>
                <option value="good_deal">Good Deal (Di Bawah Pasar)</option>
                <option value="fair_price">Fair Price (Harga Wajar)</option>
                <option value="overpriced">Overpriced (Di Atas Pasar)</option>
              </select>
            </div>

            {/* Condition Grade */}
            <div>
              <label className="block text-[11px] font-bold text-zinc-600 mb-1">
                Grade Kondisi Visual
              </label>
              <select
                value={conditionGrade}
                onChange={(e) => {
                  setConditionGrade(e.target.value);
                  setPage(1);
                }}
                className="w-full px-3 py-2 rounded-xl border border-zinc-300 text-xs bg-white"
              >
                <option value="">Semua Grade Kondisi</option>
                <option value="mulus">Mulus (Grade A)</option>
                <option value="lecet_ringan">Lecet Ringan (Grade B)</option>
                <option value="perlu_perbaikan">
                  Perlu Perbaikan (Grade C)
                </option>
              </select>
            </div>

            {/* Year */}
            <div>
              <label className="block text-[11px] font-bold text-zinc-600 mb-1">
                Tahun Perakitan
              </label>
              <input
                type="number"
                min={2010}
                max={2026}
                value={year}
                onChange={(e) => {
                  setYear(e.target.value);
                  setPage(1);
                }}
                placeholder="Contoh: 2022"
                className="w-full px-3 py-2 rounded-xl border border-zinc-300 text-xs"
              />
            </div>

            {/* Location */}
            <div>
              <label className="block text-[11px] font-bold text-zinc-600 mb-1">
                Lokasi di Bali
              </label>
              <select
                value={location}
                onChange={(e) => {
                  setLocation(e.target.value);
                  setPage(1);
                }}
                className="w-full px-3 py-2 rounded-xl border border-zinc-300 text-xs bg-white"
              >
                <option value="">Seluruh Bali</option>
                {BALI_LOCATIONS.map((loc) => (
                  <option key={loc} value={loc}>
                    {loc}
                  </option>
                ))}
              </select>
            </div>

            {/* Min Price */}
            <div>
              <label className="block text-[11px] font-bold text-zinc-600 mb-1">
                Harga Minimum (Rp)
              </label>
              <input
                type="number"
                step={1000000}
                value={minPrice}
                onChange={(e) => {
                  setMinPrice(e.target.value);
                  setPage(1);
                }}
                placeholder="Contoh: 10000000"
                className="w-full px-3 py-2 rounded-xl border border-zinc-300 text-xs"
              />
            </div>

            {/* Max Price */}
            <div>
              <label className="block text-[11px] font-bold text-zinc-600 mb-1">
                Harga Maksimum (Rp)
              </label>
              <input
                type="number"
                step={1000000}
                value={maxPrice}
                onChange={(e) => {
                  setMaxPrice(e.target.value);
                  setPage(1);
                }}
                placeholder="Contoh: 40000000"
                className="w-full px-3 py-2 rounded-xl border border-zinc-300 text-xs"
              />
            </div>
          </div>
        )}
      </div>

      {/* Summary Count Bar */}
      <div className="flex items-center justify-between text-xs text-zinc-600 px-1">
        <p>
          Menampilkan <strong className="text-zinc-900">{motorcycles.length}</strong>{' '}
          dari total <strong className="text-zinc-900">{meta.total}</strong> unit
          motor bekas terverifikasi
        </p>
        <p className="hidden sm:block font-medium text-zinc-500">
          Klik tombol timbangan di kanan atas kartu untuk membandingkan 2–3 motor
        </p>
      </div>

      {/* Showroom Catalog Grid */}
      {loading ? (
        <div className={gridClassName}>
          {Array.from({ length: 6 }).map((_, idx) => (
            <SkeletonCard key={idx} />
          ))}
        </div>
      ) : error ? (
        <ErrorState message={error} onRetry={() => fetchCatalog(page)} />
      ) : motorcycles.length === 0 ? (
        <EmptyState
          title="Tidak Ada Motor yang Sesuai Filter"
          description="Coba ubah kata kunci pencarian atau reset filter untuk melihat seluruh unit motor bekas yang tersedia di showroom."
          actionLabel="Reset Semua Filter"
          onAction={handleResetFilters}
        />
      ) : (
        <div className={gridClassName}>
          {motorcycles.map((item) => (
            <MotorcycleCard
              key={item.id}
              motorcycle={item}
              detailBasePath={detailBasePath}
            />
          ))}
        </div>
      )}

      {/* Pagination Controls */}
      {!loading && meta.last_page > 1 && (
        <div className="pt-8 flex items-center justify-center gap-2">
          <button
            type="button"
            disabled={page <= 1}
            onClick={() => setPage((p) => Math.max(1, p - 1))}
            className="inline-flex items-center gap-1 px-4 py-2.5 rounded-xl border border-zinc-300 bg-white text-xs font-extrabold text-zinc-800 disabled:opacity-40 hover:bg-zinc-100 transition"
          >
            <ChevronLeft className="w-4 h-4" />
            <span>Sebelumnya</span>
          </button>

          <span className="px-4 py-2.5 rounded-xl bg-zinc-950 text-white text-xs font-extrabold">
            Halaman {meta.current_page} / {meta.last_page}
          </span>

          <button
            type="button"
            disabled={page >= meta.last_page}
            onClick={() => setPage((p) => Math.min(meta.last_page, p + 1))}
            className="inline-flex items-center gap-1 px-4 py-2.5 rounded-xl border border-zinc-300 bg-white text-xs font-extrabold text-zinc-800 disabled:opacity-40 hover:bg-zinc-100 transition"
          >
            <span>Berikutnya</span>
            <ChevronRight className="w-4 h-4" />
          </button>
        </div>
      )}
    </section>
  );
}
