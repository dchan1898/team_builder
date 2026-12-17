import { apiRequest } from './apiClient';
import { USE_MOCK_API } from './apiMode';
import type { RecruitmentPost } from '../types/post';
export type ApplicationStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'CANCELLED';
export const APPLICATION_LABELS: Record<ApplicationStatus, string> = {
  PENDING: '수락 대기',
  ACCEPTED: '참여 확정',
  REJECTED: '거절됨',
  CANCELLED: '취소됨',
};
export interface StudyApplication {
  id: number;
  postId: number;
  postTitle: string;
  applicantId: number;
  applicant: string;
  status: ApplicationStatus;
  createdAt: string;
  updatedAt: string;
}
function requireServer() {
  if (USE_MOCK_API) throw new Error('참여 기능은 실제 서버 연결 모드에서 이용할 수 있습니다.');
}
export async function applyToStudy(id: number) {
  requireServer();
  return apiRequest<StudyApplication>(`/api/posts/${id}/applications`, { method: 'POST' });
}
export async function updateApplication(id: number, status: ApplicationStatus) {
  requireServer();
  return apiRequest<StudyApplication>(`/api/applications/${id}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ status }),
  });
}
export async function getMyApplications() {
  requireServer();
  return apiRequest<StudyApplication[]>('/api/applications/me');
}
export async function getApplicants(id: number) {
  requireServer();
  return apiRequest<StudyApplication[]>(`/api/posts/${id}/applications`);
}
export async function getMyStudies() {
  requireServer();
  return apiRequest<RecruitmentPost[]>('/api/study-groups/me');
}
