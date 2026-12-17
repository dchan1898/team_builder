import { apiRequest } from './apiClient';
import { USE_MOCK_API } from './apiMode';
import { mockGetMyProfile, mockUpdateMyProfile } from './mockStorage';
import type { UpdateProfileRequest, UserProfile } from '../types/user';

export async function getMyProfile() {
  if (USE_MOCK_API) {
    return mockGetMyProfile();
  }

  return apiRequest<UserProfile>('/api/profile/me');
}

export async function updateMyProfile(data: UpdateProfileRequest) {
  if (USE_MOCK_API) {
    return mockUpdateMyProfile(data);
  }

  return apiRequest<UserProfile>('/api/profile/me', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(data),
  });
}

/*
  테스트 중에는 localStorage 기반 임시 프로필을 사용합니다.
  백엔드 연계 시 VITE_USE_MOCK_API=false로 전환합니다.
*/
