'use client';

import React, { useEffect } from 'react';
import { usePathname, useRouter } from 'next/navigation';
import { Loader2 } from 'lucide-react';
import { useAuth } from '@/hooks/useAuth';
import { Navbar } from '@/components/shared/Navbar';
import { Footer } from '@/components/shared/Footer';
import { MobileBottomNav } from '@/components/shared/MobileBottomNav';
import { FloatingCompareBar } from '@/components/shared/FloatingCompareBar';

interface AppShellProps {
  children: React.ReactNode;
}

export function AppShell({ children }: AppShellProps) {
  const pathname = usePathname() || '/';
  const router = useRouter();
  const { isAuthenticated, isAdmin, isLoading } = useAuth();

  const isAdminRoute = pathname.startsWith('/admin');
  const isGarageRoute = pathname.startsWith('/garasi-saya');
  const isAuthRoute = pathname === '/login' || pathname === '/register';
  const isDashboardRoute = isGarageRoute || isAdminRoute;

  // Strict 3-Zone Role Separation Guard:
  // 1. Admin (isAuthenticated && isAdmin): Locked strictly to /admin
  // 2. Member (isAuthenticated && !isAdmin): Cannot access /admin or /login|/register -> /garasi-saya
  // 3. Guest (!isAuthenticated): Cannot access /garasi-saya or /admin -> /login
  let redirectTarget: string | null = null;
  if (!isLoading) {
    if (isAuthenticated && isAdmin) {
      if (!isAdminRoute) {
        redirectTarget = '/admin';
      }
    } else if (isAuthenticated && !isAdmin) {
      if (isAdminRoute || isAuthRoute) {
        redirectTarget = '/garasi-saya';
      }
    } else {
      if (isAdminRoute || isGarageRoute) {
        redirectTarget = '/login';
      }
    }
  }

  useEffect(() => {
    if (!isLoading && redirectTarget) {
      router.replace(redirectTarget);
    }
  }, [isLoading, redirectTarget, router]);

  // Prevent flashing protected dashboard shells while auth resolves
  if (isLoading && isDashboardRoute) {
    return (
      <div
        className={`min-h-screen flex flex-col items-center justify-center p-6 ${
          isAdminRoute
            ? 'bg-slate-950 text-slate-100'
            : 'bg-slate-50 text-slate-700'
        }`}
      >
        <Loader2
          className={`w-9 h-9 animate-spin mb-3 ${
            isAdminRoute ? 'text-rose-500' : 'text-red-600'
          }`}
        />
        <p className="text-xs font-bold tracking-wide uppercase opacity-75">
          Memverifikasi sesi akses...
        </p>
      </div>
    );
  }

  // Block rendering mismatched zone while router.replace executes
  if (!isLoading && redirectTarget) {
    const useDarkSplash = isAdmin || isAdminRoute;
    return (
      <div
        className={`min-h-screen flex flex-col items-center justify-center p-6 ${
          useDarkSplash
            ? 'bg-slate-950 text-slate-100'
            : 'bg-slate-50 text-slate-700'
        }`}
      >
        <Loader2
          className={`w-9 h-9 animate-spin mb-3 ${
            useDarkSplash ? 'text-rose-500' : 'text-red-600'
          }`}
        />
        <p className="text-xs font-bold tracking-wide uppercase opacity-75">
          Mengalihkan ke zona akses Anda...
        </p>
      </div>
    );
  }

  if (isDashboardRoute) {
    return <>{children}</>;
  }

  // Guest & Member Layout: Top Navbar & Footer for catalogs, certificates, comparison, and simulator
  return (
    <div className="min-h-screen flex flex-col bg-slate-50 text-slate-900">
      <Navbar />
      <main className="flex-1">{children}</main>
      <FloatingCompareBar />
      <Footer />
      <MobileBottomNav />
    </div>
  );
}
