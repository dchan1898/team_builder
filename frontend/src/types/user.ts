export interface UserProfile {
  name: string;
  university: string;
  major: string;
  desiredRole: string;
  techStack: string;
  introduction: string;
  availability: string;
  profileVisibility: string;
}

export type UpdateProfileRequest = UserProfile;
