import { USE_MOCK_API } from './apiMode';

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? '';
// All server profiles use CSRF; mock operations bypass this client.
const REQUIRE_CSRF = true;
let csrfToken: string | null = null;

export class ApiError extends Error {
  readonly status: number;
  constructor(message: string, status: number) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
  }
}

async function getCsrfToken(): Promise<string> {
  if (csrfToken) return csrfToken;
  const response = await fetch(`${API_BASE_URL}/api/auth/csrf`, { credentials: 'include' });
  if (!response.ok) throw new ApiError('보안 토큰을 가져올 수 없습니다.', response.status);
  const data = (await response.json()) as { token?: unknown };
  if (typeof data.token !== 'string' || !data.token)
    throw new Error('서버 보안 토큰 형식이 올바르지 않습니다.');
  csrfToken = data.token;
  return csrfToken;
}

// Serialize local diagnosis calls so the first response establishes its session cookie
// before a concurrent request (including React StrictMode) can create another session.
let localDiagnosisQueue: Promise<unknown> = Promise.resolve();
const isLocalDiagnosis = (path: string) => USE_MOCK_API && /^\/api\/diagnoses(?:\/|$)/.test(path);

export function apiRequest<T>(path: string, options: RequestInit = {}): Promise<T> {
  if (!isLocalDiagnosis(path)) return sendRequest<T>(path, options);
  const pending = localDiagnosisQueue.then(() => sendRequest<T>(path, options));
  localDiagnosisQueue = pending.catch(() => undefined);
  return pending;
}

async function sendRequest<T>(path: string, options: RequestInit): Promise<T> {
  const method = (options.method ?? 'GET').toUpperCase();
  const headers = new Headers(options.headers);
  if (isLocalDiagnosis(path)) {
    headers.set('X-Local-Diagnosis', 'true');
  }
  if (REQUIRE_CSRF && !['GET', 'HEAD', 'OPTIONS', 'TRACE'].includes(method)) {
    headers.set('X-XSRF-TOKEN', await getCsrfToken());
  }
  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...options,
    credentials: 'include',
    headers,
  });
  if (REQUIRE_CSRF && (response.status === 401 || response.status === 403)) {
    // Invalidate cached token; a subsequent explicit retry requests a new one.
    csrfToken = null;
  }
  if (!response.ok) {
    const errorBody = (await response.json().catch(() => null)) as { message?: string } | null;
    throw new ApiError(errorBody?.message ?? `API 요청 실패: ${response.status}`, response.status);
  }
  if (response.status === 204) return undefined as T;
  const responseText = await response.text();
  if (!responseText) return undefined as T;
  return JSON.parse(responseText) as T;
}
