import StudyBrand from './StudyBrand';
import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { USE_MOCK_API } from '../api/apiMode';
import '../styles/Study.css';
import '../styles/Auth.css';

interface Props {
  eyebrow: string;
  title: string;
  description: string;
  children: ReactNode;
}

export default function AuthLayout({ eyebrow, title, description, children }: Props) {
  return (
    <div className="study-app auth-app">
      <header className="study-header">
        <StudyBrand />
        <nav aria-label="계정 메뉴">
          <Link to="/login">로그인</Link>
          <Link to="/signup">회원가입</Link>
        </nav>
      </header>
      <main className="auth-main">
        <section className="auth-intro" aria-labelledby="auth-intro-title">
          <p className="eyebrow">LEARN TOGETHER IN CHUNGJU</p>
          <h2 id="auth-intro-title">
            같은 관심에서 시작해,
            <br />
            함께 배우는 사이로.
          </h2>
          <p>
            학교와 지인 관계를 넘어
            <br />
            작은 학습 목표를 함께할 동료를 만나보세요.
          </p>
          <div className="auth-schools">
            <span>건국대학교 글로컬캠퍼스</span>
            <span>한국교통대학교 충주캠퍼스</span>
          </div>
          <ol className="auth-values">
            <li>관심 주제와 일정으로 모임 찾기</li>
            <li>학습 수준을 확인하고 스터디 추천받기</li>
            <li>부담 없이 시작하는 오프라인 학습</li>
          </ol>
        </section>
        <section className="auth-panel" aria-labelledby="auth-heading">
          <p className="eyebrow">{eyebrow}</p>
          <h1 id="auth-heading">{title}</h1>
          <p className="auth-description">{description}</p>
          {USE_MOCK_API && (
            <p className="auth-notice">모의 인증 모드입니다. 실제 이메일을 발송하지 않습니다.</p>
          )}
          {children}
        </section>
      </main>
      <footer className="study-footer">작은 목표로 시작하는 오프라인 공동 학습</footer>
    </div>
  );
}
