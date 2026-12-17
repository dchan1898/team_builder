import type { StudyDetails } from './studyContent';
import { encodeStudyContent } from './studyContent';
import { apiRequest } from './apiClient';
import { USE_MOCK_API } from './apiMode';
import { mockCreatePost, mockGetPost, mockGetPosts } from './mockStorage';
import type { RecruitmentPost } from '../types/post';

export async function getPosts() {
  if (USE_MOCK_API) {
    return mockGetPosts();
  }

  return apiRequest<RecruitmentPost[]>('/api/posts');
}

export async function getPost(postId: number) {
  if (USE_MOCK_API) {
    return mockGetPost(postId);
  }

  return apiRequest<RecruitmentPost>(`/api/posts/${postId}`);
}

export async function createPost(title: string, contents: string, details?: StudyDetails) {
  if (USE_MOCK_API) {
    return mockCreatePost(title, details ? encodeStudyContent(details) : contents);
  }

  return apiRequest<RecruitmentPost>('/api/posts', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      title,
      contents,
      ...(details
        ? {
            topic: details.topic,
            tags: details.tags,
            goal: details.goal,
            startAt: details.startAt ? new Date(details.startAt).toISOString() : null,
            endAt: details.endAt ? new Date(details.endAt).toISOString() : null,
            location: details.location,
            capacity: details.capacity,
            studyMode: details.studyMode ?? 'GENERAL',
          }
        : {}),
    }),
  });
}

/*
  테스트 중에는 localStorage 기반 임시 게시물을 사용합니다.
  백엔드 연계 시 VITE_USE_MOCK_API=false로 전환합니다.
*/
