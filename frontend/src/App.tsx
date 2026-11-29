import { Navigate, Route, Routes } from 'react-router-dom';
import { Layout } from './components/Layout';
import { RequireRole } from './components/RequireRole';
import { HomePage } from './pages/HomePage';
import { VerifyPage } from './pages/VerifyPage';
import { TransparencyPage } from './pages/TransparencyPage';
import { LoginPage } from './pages/LoginPage';
import { RegisterPage } from './pages/RegisterPage';
import { CandidatePortal } from './pages/CandidatePortal';
import { RecruiterPortal } from './pages/RecruiterPortal';
import { CoordinatorPortal } from './pages/CoordinatorPortal';

export default function App() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route path="/" element={<HomePage />} />
        <Route path="/verify" element={<VerifyPage />} />
        <Route path="/transparency" element={<TransparencyPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/candidate" element={<RequireRole role="CANDIDATE"><CandidatePortal /></RequireRole>} />
        <Route path="/recruiter" element={<RequireRole role="RECRUITER"><RecruiterPortal /></RequireRole>} />
        <Route path="/coordinator" element={<RequireRole role="COORDINATOR"><CoordinatorPortal /></RequireRole>} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  );
}
