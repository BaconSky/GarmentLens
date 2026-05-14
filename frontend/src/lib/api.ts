export type ClassificationStatus = 'PENDING' | 'CLASSIFIED' | 'FAILED';
export type WorkflowStatus = 'OPEN' | 'DONE';

export type Garment = {
  id: string;
  imageUrl: string;
  type: string | null;
  damage: string | null;
  material: string | null;
  complexity: string | null;
  classificationStatus: ClassificationStatus;
  workflowStatus: WorkflowStatus;
  createdAt: string;
  updatedAt: string;
};

export type Override = {
  type?: string;
  damage?: string;
  material?: string;
  complexity?: string;
};

const BASE = '/api/garments';

async function jsonOrThrow<T>(res: Response): Promise<T> {
  if (!res.ok) {
    const body = await res.json().catch(() => ({}));
    throw new Error(body.message || `Request failed: ${res.status}`);
  }
  return res.json();
}

export async function listGarments(): Promise<Garment[]> {
  return jsonOrThrow(await fetch(BASE));
}

export async function uploadGarment(file: File): Promise<Garment> {
  const form = new FormData();
  form.append('image', file);
  return jsonOrThrow(await fetch(BASE, { method: 'POST', body: form }));
}

export async function overrideGarment(id: string, body: Override): Promise<Garment> {
  // Empty strings would overwrite backend values with "" — convert to null so the
  // backend treats them as "no change" (its OverrideRequest contract: null = leave).
  const sanitized = Object.fromEntries(
    Object.entries(body).map(([k, v]) => [k, v === '' ? null : v])
  );
  return jsonOrThrow(await fetch(`${BASE}/${id}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(sanitized),
  }));
}

export async function markGarmentDone(id: string): Promise<Garment> {
  return jsonOrThrow(await fetch(`${BASE}/${id}/done`, { method: 'POST' }));
}
