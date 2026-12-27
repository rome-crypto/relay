export type Phase = 'setup' | 'login' | 'ready';
export type Bootstrap = { phase: Phase; csrf: string };
export type Host = {
  id: string;
  name: string;
  platform: string;
  architecture: string;
  state: 'online';
  capabilities: Record<string, boolean>;
};
export type Shell = { id: string; name: string; createdAt: string; projectId?: string | null };

export class RequestError extends Error {
  constructor(readonly status: number, readonly detail?: string) { super(detail); }
}

export async function api<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(`/api/${path}`, { ...init, cache: 'no-store' });
  if (!response.ok) {
    let detail: string | undefined;
    if (response.headers.get('content-type')?.includes('json')) {
      const problem: { detail?: string } = await response.json();
      detail = problem.detail;
    }
    throw new RequestError(response.status, detail);
  }
  return response.status === 204 ? undefined as T : response.json() as Promise<T>;
}

export function change<T>(path: string, csrf: string, fields?: FormData, method = 'POST') {
  const body = fields && new URLSearchParams();
  fields?.forEach((value, key) => {
    if (typeof value === 'string') body?.append(key, value);
  });
  return api<T>(path, { method, headers: { 'X-CSRF-TOKEN': csrf }, body });
}
