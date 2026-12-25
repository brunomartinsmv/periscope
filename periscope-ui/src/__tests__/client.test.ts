import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  apiRequest,
  clearSession,
  getStoredToken,
  setStoredToken,
  setUnauthorizedHandler,
} from '../api/client';
import { downloadFile } from '../api/files';
import { formatUtcDate } from '../utils/format';

describe('apiRequest client', () => {
  afterEach(() => {
    clearSession();
    setUnauthorizedHandler(null);
    vi.restoreAllMocks();
  });

  it('sends credentials include, never writes JWT to localStorage, and sets Authorization header', async () => {
    setStoredToken('mem-token-123');
    expect(localStorage.getItem('periscope.token')).toBeNull();
    expect(getStoredToken()).toBe('mem-token-123');

    const fetchMock = vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(JSON.stringify({ ok: true }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    const res = await apiRequest<{ ok: boolean }>('/projects');
    expect(res.ok).toBe(true);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [, init] = fetchMock.mock.calls[0];
    expect(init?.credentials).toBe('include');
    expect(new Headers(init?.headers).get('Authorization')).toBe('Bearer mem-token-123');
  });

  it('clears session and invokes unauthorized handler on 401', async () => {
    setStoredToken('stale-token');
    const handler = vi.fn();
    setUnauthorizedHandler(handler);

    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(JSON.stringify({ error: 'Token revoked', status: 401 }), {
        status: 401,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    await expect(apiRequest('/projects')).rejects.toThrow('Token revoked');
    expect(getStoredToken()).toBeNull();
    expect(handler).toHaveBeenCalledTimes(1);
  });

  it('routes downloadFile through apiRequest so 401 triggers unauthorized cleanup', async () => {
    setStoredToken('expired-token');
    const handler = vi.fn();
    setUnauthorizedHandler(handler);

    vi.spyOn(globalThis, 'fetch').mockResolvedValue(
      new Response(JSON.stringify({ error: 'Unauthorized', status: 401 }), {
        status: 401,
        headers: { 'Content-Type': 'application/json' },
      }),
    );

    await expect(downloadFile('file-1', 'doc.pdf')).rejects.toThrow('Unauthorized');
    expect(getStoredToken()).toBeNull();
    expect(handler).toHaveBeenCalledTimes(1);
  });

  it('formats UTC midnight ISO dates in UTC without timezone drift', () => {
    expect(formatUtcDate('2024-01-10T00:00:00Z', 'pt-BR')).toBe('10/01/2024');
    expect(formatUtcDate('not-a-date', 'pt-BR')).toBe('not-a-date');
    expect(formatUtcDate(null, 'pt-BR')).toBe('—');
  });
});
