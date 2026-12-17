import { useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { USE_MOCK_API } from '../api/apiMode';
import { signup } from '../api/authApi';
import AuthLayout from '../components/AuthLayout';

export default function SignupPage() {
  const navigate = useNavigate();
  const [university, setUniversity] = useState<'KNUT' | 'KONKUK_GLOCAL'>('KNUT');
  const [nickname, setNickname] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [passwordCheck, setPasswordCheck] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function handleSignup(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (busy) return;
    setError('');
    if (password !== passwordCheck) {
      setError('비밀번호가 일치하지 않습니다.');
      return;
    }
    const domain = email.trim().split('@')[1]?.toLowerCase();
    const domains = university === 'KNUT' ? ['ut.ac.kr', 'a.ut.ac.kr'] : ['kku.ac.kr'];
    if (!domains.includes(domain)) {
      setError('선택한 대학의 학교 이메일을 입력해주세요.');
      return;
    }
    if (nickname.trim().length < 2) {
      setError('닉네임은 2~20자로 입력해주세요.');
      return;
    }
    if (new TextEncoder().encode(password).length > 72) {
      setError('비밀번호는 UTF-8 기준 72바이트 이하여야 합니다.');
      return;
    }
    setBusy(true);
    try {
      await signup({
        email: email.trim().toLowerCase(),
        password,
        university,
        nickname: nickname.trim(),
      });
      navigate('/email-verification');
    } catch (e) {
      setError(e instanceof Error ? e.message : '회원가입에 실패했습니다. 다시 시도해주세요.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthLayout
      eyebrow="START LEARNING TOGETHER"
      title="함께 공부할 준비됐나요?"
      description="학교 이메일을 인증하고 함께 공부할 동료를 만나보세요."
    >
      {!USE_MOCK_API && (
        <p className="auth-notice">
          학교 이메일 소유를 확인합니다. 재학 여부를 별도로 증명하지는 않습니다.
        </p>
      )}
      <form className="auth-form" onSubmit={handleSignup} aria-busy={busy}>
        <fieldset disabled={busy}>
          <label htmlFor="signup-university">대학</label>
          <select
            id="signup-university"
            value={university}
            onChange={(e) => setUniversity(e.target.value as typeof university)}
          >
            <option value="KNUT">국립한국교통대학교</option>
            <option value="KONKUK_GLOCAL">건국대학교 글로컬캠퍼스</option>
          </select>
          <p className="muted">
            {university === 'KNUT' ? '@ut.ac.kr / @a.ut.ac.kr' : '@kku.ac.kr'} 학교 이메일을
            사용해주세요.
          </p>
          <label htmlFor="signup-nickname">닉네임</label>
          <input
            id="signup-nickname"
            autoComplete="nickname"
            minLength={2}
            maxLength={20}
            required
            value={nickname}
            onChange={(e) => setNickname(e.target.value)}
          />

          <label htmlFor="signup-email">이메일</label>
          <input
            id="signup-email"
            name="email"
            type="email"
            autoComplete="email"
            required
            maxLength={254}
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder="이메일 주소"
          />
          <label htmlFor="signup-password">비밀번호</label>
          <input
            id="signup-password"
            name="password"
            type="password"
            autoComplete="new-password"
            required
            maxLength={72}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            placeholder="비밀번호를 설정하세요"
          />
          <label htmlFor="signup-password-check">비밀번호 확인</label>
          <input
            id="signup-password-check"
            name="passwordCheck"
            type="password"
            autoComplete="new-password"
            required
            maxLength={72}
            value={passwordCheck}
            onChange={(e) => setPasswordCheck(e.target.value)}
            placeholder="비밀번호를 다시 입력하세요"
          />
          {error && (
            <p className="auth-error" role="alert">
              {error}
            </p>
          )}
          <button className="primary auth-submit" type="submit">
            {busy ? '가입 처리 중…' : '가입하고 이메일 인증'}
          </button>
        </fieldset>
      </form>
      <p className="auth-bottom">
        이미 계정이 있나요? <Link to="/login">로그인</Link>
      </p>
    </AuthLayout>
  );
}
