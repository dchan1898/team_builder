import { ApiError, apiRequest } from './apiClient';
import { USE_MOCK_API } from './apiMode';
import {
  mockHasAuthenticatedUser,
  mockLogin,
  mockLogout,
  mockResendVerificationCode,
  mockSignup,
  mockVerifyEmail,
} from './mockStorage';
import type { EmailVerificationRequest, LoginRequest, SignupRequest } from '../types/auth';

export async function login(data: LoginRequest) {
  if (USE_MOCK_API) {
    return mockLogin(data);
  }

  return apiRequest<void>('/api/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  });
}

export async function signup(data: SignupRequest) {
  if (USE_MOCK_API) {
    return mockSignup(data);
  }

  return apiRequest<void>('/api/auth/signup', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  });
}

export async function verifyEmail(data: EmailVerificationRequest) {
  if (USE_MOCK_API) {
    return mockVerifyEmail(data);
  }

  return apiRequest<void>('/api/auth/email/verify', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  });
}

export async function resendVerificationCode() {
  if (USE_MOCK_API) {
    return mockResendVerificationCode();
  }

  return apiRequest<void>('/api/auth/email/resend', {
    method: 'POST',
  });
}

/*
  테스트 중에는 VITE_USE_MOCK_API가 false가 아닌 한 임시 저장소를 사용합니다.
  백엔드 연계 시 VITE_USE_MOCK_API=false로 설정하면 기존 API 경로를 사용합니다.
*/

// Reuse the existing protected endpoint; do not infer authentication from local flags.
export async function hasAuthenticatedSession(): Promise<boolean> {
  if (USE_MOCK_API) return mockHasAuthenticatedUser();
  try {
    await apiRequest<unknown>('/api/profile/me');
    return true;
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) return false;
    throw error;
  }
}

export async function logout(): Promise<void> {
  if (USE_MOCK_API) return mockLogout();
  await apiRequest<void>('/api/auth/logout', { method: 'POST' });
}
