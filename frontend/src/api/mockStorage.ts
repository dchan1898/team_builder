import type { EmailVerificationRequest, LoginRequest, SignupRequest } from '../types/auth';
import type { RecruitmentPost } from '../types/post';
import type { UpdateProfileRequest, UserProfile } from '../types/user';

const MOCK_VERIFICATION_CODE = '123456';
const DEFAULT_TEST_EMAIL = 'test@univ.ac.kr';
const DEFAULT_TEST_PASSWORD = '1234';

const STORAGE_KEYS = {
  users: 'capstoneMockUsers',
  currentUser: 'capstoneMockCurrentUser',
  pendingEmail: 'capstoneMockPendingEmail',
  posts: 'capstoneMockPosts',
};

interface MockUser {
  email: string;
  password: string;
  verified: boolean;
}

function readJson<T>(key: string, fallback: T): T {
  const saved = localStorage.getItem(key);

  if (!saved) {
    return fallback;
  }

  try {
    return JSON.parse(saved) as T;
  } catch {
    return fallback;
  }
}

function writeJson<T>(key: string, value: T) {
  localStorage.setItem(key, JSON.stringify(value));
}

function getUsers() {
  const users = readJson<MockUser[]>(STORAGE_KEYS.users, []);

  if (!users.some((user) => user.email === DEFAULT_TEST_EMAIL)) {
    users.push({
      email: DEFAULT_TEST_EMAIL,
      password: DEFAULT_TEST_PASSWORD,
      verified: true,
    });
    writeJson(STORAGE_KEYS.users, users);
  }

  return users;
}
function getCurrentEmail() {
  return sessionStorage.getItem(STORAGE_KEYS.currentUser) ?? DEFAULT_TEST_EMAIL;
}

function getProfileKey(email: string) {
  return `capstoneMockProfile:${email}`;
}

function createDefaultProfile(email: string): UserProfile {
  return {
    name: email === DEFAULT_TEST_EMAIL ? '김철수' : email.split('@')[0],
    university: '국립한국교통대학교',
    major: '컴퓨터공학',
    desiredRole: '프론트엔드',
    techStack: 'React, TypeScript',
    introduction: '공동 학습을 위한 모의 프로필입니다.',
    availability: '평일 오후',
    profileVisibility: '공개',
  };
}

function getDefaultPosts(): RecruitmentPost[] {
  return [
    {
      id: 1,
      title: '함께 공부할 동료를 찾습니다',
      contents: '관심 주제와 가능한 시간을 나누며 작은 스터디를 시작해보세요.',
      author: '김철수',
      date: '2026.10.07',
    },
  ];
}

export async function mockLogin(data: LoginRequest) {
  const user = getUsers().find(
    (item) => item.email === data.email && item.password === data.password,
  );

  if (!user) {
    throw new Error('이메일 또는 비밀번호가 일치하지 않습니다.');
  }

  if (!user.verified) {
    throw new Error('이메일 인증이 필요합니다.');
  }

  sessionStorage.setItem(STORAGE_KEYS.currentUser, user.email);
}
export async function mockSignup(data: SignupRequest) {
  const users = getUsers();

  if (users.some((user) => user.email === data.email)) {
    throw new Error('이미 가입된 이메일입니다.');
  }

  users.push({
    email: data.email,
    password: data.password,
    verified: false,
  });

  writeJson(STORAGE_KEYS.users, users);
  sessionStorage.setItem(STORAGE_KEYS.pendingEmail, data.email);

  writeJson(getProfileKey(data.email), createDefaultProfile(data.email));
}

export async function mockVerifyEmail(data: EmailVerificationRequest) {
  if (data.code !== MOCK_VERIFICATION_CODE) {
    throw new Error('인증 코드가 일치하지 않습니다.');
  }

  const pendingEmail = sessionStorage.getItem(STORAGE_KEYS.pendingEmail);

  if (!pendingEmail) {
    throw new Error('인증 대기 중인 계정이 없습니다.');
  }

  const users = getUsers();
  const user = users.find((item) => item.email === pendingEmail);

  if (!user) {
    throw new Error('가입 정보를 찾을 수 없습니다.');
  }

  user.verified = true;
  writeJson(STORAGE_KEYS.users, users);
  sessionStorage.removeItem(STORAGE_KEYS.pendingEmail);
}

export async function mockResendVerificationCode() {
  const pendingEmail = sessionStorage.getItem(STORAGE_KEYS.pendingEmail);

  if (!pendingEmail) {
    throw new Error('인증 대기 중인 계정이 없습니다.');
  }
}
export async function mockGetMyProfile() {
  const email = getCurrentEmail();
  const key = getProfileKey(email);
  const saved = readJson<UserProfile | null>(key, null);

  if (saved) {
    return saved;
  }

  const profile = createDefaultProfile(email);
  writeJson(key, profile);

  return profile;
}

export async function mockUpdateMyProfile(data: UpdateProfileRequest) {
  const email = getCurrentEmail();
  writeJson(getProfileKey(email), data);

  return data;
}

export async function mockGetPosts() {
  const saved = readJson<RecruitmentPost[] | null>(STORAGE_KEYS.posts, null);

  if (saved) {
    return saved;
  }

  const posts = getDefaultPosts();
  writeJson(STORAGE_KEYS.posts, posts);

  return posts;
}

export async function mockGetPost(postId: number) {
  const posts = await mockGetPosts();
  const post = posts.find((item) => item.id === postId);

  if (!post) {
    throw new Error('게시물을 찾을 수 없습니다.');
  }

  return post;
}
export async function mockCreatePost(title: string, contents: string) {
  const posts = await mockGetPosts();
  const profile = await mockGetMyProfile();

  const now = new Date();
  const date = [
    now.getFullYear(),
    String(now.getMonth() + 1).padStart(2, '0'),
    String(now.getDate()).padStart(2, '0'),
  ].join('.');

  const post: RecruitmentPost = {
    id: Date.now(),
    title,
    contents,
    author: profile.name || '테스트 사용자',
    date,
  };

  writeJson(STORAGE_KEYS.posts, [post, ...posts]);

  return post;
}

export const mockTestInfo = {
  email: DEFAULT_TEST_EMAIL,
  password: DEFAULT_TEST_PASSWORD,
  verificationCode: MOCK_VERIFICATION_CODE,
};

// Unlike getCurrentEmail, this check must never fall back to the demo account.
export function mockHasAuthenticatedUser(): boolean {
  const email = sessionStorage.getItem(STORAGE_KEYS.currentUser);
  return email !== null && getUsers().some((user) => user.email === email && user.verified);
}

export function mockLogout(): void {
  sessionStorage.removeItem(STORAGE_KEYS.currentUser);
}
