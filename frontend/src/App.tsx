import { BrowserRouter, Routes, Route, Navigate } from 'react-router-dom';
import LoginPage from './pages/LoginPage';
import SignupPage from './pages/SignupPage';
import EmailVerificationPage from './pages/EmailVerificationPage';
import MainPage from './pages/MainPage';
import ProfilePage from './pages/ProfilePage';
import ProfileEditPage from './pages/ProfileEditPage';
import PostCreatePage from './pages/PostCreatePage';
import PostDetailPage from './pages/PostDetailPage';

import MessagesPage from './pages/MessagesPage';
import DiagnosisResultPage from './pages/DiagnosisResultPage';
import LearningHistoryPage from './pages/LearningHistoryPage';
import RecommendationsPage from './pages/RecommendationsPage';
import MyStudiesPage from './pages/MyStudiesPage';
import StudyProgressPage from './pages/StudyProgressPage';
import ActualAssessmentPage from './pages/ActualAssessmentPage';

function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<Navigate to="/login" replace />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/signup" element={<SignupPage />} />
        <Route path="/email-verification" element={<EmailVerificationPage />} />
        <Route path="/diagnosis" element={<StudyProgressPage />} />
        <Route path="/diagnosis/preview" element={<Navigate to="/diagnosis" replace />} />
        <Route path="/diagnosis/preview/solve" element={<Navigate to="/diagnosis" replace />} />
        <Route path="/diagnosis/solve" element={<ActualAssessmentPage />} />
        <Route path="/diagnosis/result" element={<DiagnosisResultPage />} />
        <Route path="/studies/me" element={<MyStudiesPage />} />
        <Route path="/study-history" element={<LearningHistoryPage />} />
        <Route path="/diagnosis/result/:diagnosisId" element={<DiagnosisResultPage />} />
        <Route path="/recommendations" element={<RecommendationsPage />} />
        <Route path="/messages" element={<MessagesPage />} />
        <Route path="/messages/:roomId" element={<MessagesPage />} />
        <Route path="/main" element={<MainPage />} />
        <Route path="/profile" element={<ProfilePage />} />
        <Route path="/profile/edit" element={<ProfileEditPage />} />
        <Route path="/post/create" element={<PostCreatePage />} />
        <Route path="/post/:postId" element={<PostDetailPage />} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
    </BrowserRouter>
  );
}

export default App;
