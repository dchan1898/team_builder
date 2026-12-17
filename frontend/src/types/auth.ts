export interface LoginRequest {
  email: string;
  password: string;
}

export interface SignupRequest {
  university: 'KNUT' | 'KONKUK_GLOCAL';
  nickname: string;
  email: string;
  password: string;
}

export interface EmailVerificationRequest {
  code: string;
}
