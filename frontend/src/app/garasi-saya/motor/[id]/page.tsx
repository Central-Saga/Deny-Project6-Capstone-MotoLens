'use client';

import React from 'react';
import { useParams } from 'next/navigation';
import { MotorcycleDetailWorkspace } from '@/components/features/MotorcycleDetailWorkspace';

export default function MemberMotorcycleDetailPage() {
  const params = useParams<{ id: string }>();
  return (
    <MotorcycleDetailWorkspace
      motorcycleId={params?.id}
      inMemberWorkspace
    />
  );
}
