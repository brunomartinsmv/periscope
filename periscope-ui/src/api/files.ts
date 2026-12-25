import { apiRequest } from './client';
import type { Patent } from '../types';

export async function downloadFile(fileId: string, filename?: string): Promise<void> {
  const blob = await apiRequest<Blob>(`/files/${fileId}`, { responseType: 'blob' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename || fileId;
  a.click();
  URL.revokeObjectURL(url);
}

export function uploadPatentFile(
  patentId: string,
  file: File,
  kind: 'presentation' | 'patentInfo' = 'presentation',
): Promise<Patent> {
  const formData = new FormData();
  formData.append('file', file);
  return apiRequest<Patent>(`/files/patents/${patentId}?kind=${kind}`, {
    method: 'POST',
    formData,
  });
}
