import type { RecruitmentPost } from '../types/post';
export interface StudyDetails {
  topic: string;
  tags: string[];
  goal: string;
  startAt: string;
  endAt: string;
  location: string;
  capacity: number;
  description: string;
  studyMode?: 'GENERAL' | 'MENTOR_MENTEE';
}
// Temporary compatibility envelope for the existing title/contents API.
const PREFIX = '[CHUNGJU_STUDY_V1]\n';
export const encodeStudyContent = (d: StudyDetails) => PREFIX + JSON.stringify(d);
export function decodeStudyContent(s: string): StudyDetails | null {
  if (!s.startsWith(PREFIX)) return null;
  try {
    const d = JSON.parse(s.slice(PREFIX.length));
    if (
      !d ||
      typeof d !== 'object' ||
      !['topic', 'goal', 'startAt', 'endAt', 'location', 'description'].every(
        (k) => typeof d[k] === 'string',
      ) ||
      !Array.isArray(d.tags) ||
      !d.tags.every((t: unknown) => typeof t === 'string') ||
      !Number.isInteger(d.capacity) ||
      d.capacity < 2 ||
      d.capacity > 4
    )
      return null;
    return d;
  } catch {
    return null;
  }
}
export function formatSchedule(a: string, b: string) {
  if (!a && !b) return '일정 추후 협의';
  const x = new Date(a),
    y = new Date(b);
  if (!Number.isFinite(+x) || !Number.isFinite(+y)) return '일정 미등록';
  return x.toLocaleString('ko-KR') + ' ~ ' + y.toLocaleString('ko-KR');
}

export function getStudyDetails(post: RecruitmentPost): StudyDetails | null {
  if (post.topic && post.goal && post.location && post.capacity) {
    return {
      topic: post.topic,
      goal: post.goal,
      startAt: post.startAt ?? '',
      endAt: post.endAt ?? '',
      location: post.location,
      capacity: post.capacity,
      tags: post.tags ?? [],
      description: post.contents,
      studyMode: post.studyMode ?? 'GENERAL',
    };
  }
  return decodeStudyContent(post.contents);
}
