export interface RecruitmentPost {
  id: number;
  title: string;
  contents: string;
  author: string;
  date: string;
  authorId?: number;
  topic?: string | null;
  tags?: string[];
  goal?: string | null;
  startAt?: string | null;
  endAt?: string | null;
  location?: string | null;
  capacity?: number | null;
  studyMode?: 'GENERAL' | 'MENTOR_MENTEE';
  roles?: Record<string, 'MENTOR' | 'MENTEE'>;
  mentorCandidateUserIds?: number[];
  confirmedCount?: number | null;
  recruitmentStatus?: 'OPEN' | 'FULL' | 'CLOSED' | 'LEGACY';
  canManage?: boolean;
  myApplicationStatus?: 'PENDING' | 'ACCEPTED' | 'REJECTED' | 'CANCELLED' | null;
}
