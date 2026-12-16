import React, { useState, useEffect, useCallback } from 'react';
import { Routes, Route, Navigate } from 'react-router-dom';
import { AuthProvider, useAuth } from './context/AuthContext';
import ProtectedRoute from './components/ProtectedRoute';
import Sidebar from './components/Sidebar';
import Navbar from './components/Navbar';

// Pages
import LoginPage from './pages/LoginPage';
import RegisterPage from './pages/RegisterPage';
import DashboardPage from './pages/DashboardPage';
import ProjectsPage from './pages/ProjectsPage';
import ProjectDetailPage from './pages/ProjectDetailPage';
import ActivityPage from './pages/ActivityPage';
import CollaborationPage from './pages/CollaborationPage';
import BlockchainPage from './pages/BlockchainPage';
import SettingsPage from './pages/SettingsPage';
import AdminPage from './pages/AdminPage';
import AcceptInvitationPage from './pages/AcceptInvitationPage';

import { authApi } from './api';

function AppLayout() {
  const { isAuthenticated, activeOrg, switchOrg } = useAuth();
  const [orgs, setOrgs] = useState([]);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);

  const refreshOrgs = useCallback(() => {
    if (isAuthenticated) {
      authApi.me()
        .then(r => {
          const profile = r.data;
          setOrgs(profile.organizations || []);
        })
        .catch(() => {});
    }
  }, [isAuthenticated]);

  useEffect(() => {
    refreshOrgs();
  }, [refreshOrgs, activeOrg?.id]);

  if (!isAuthenticated) {
    return (
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
        <Route path="/accept-invitation" element={<AcceptInvitationPage />} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
    );
  }

  return (
    <div className="app-container">
      {mobileMenuOpen && (
        <div className="sidebar-backdrop" onClick={() => setMobileMenuOpen(false)} />
      )}
      <Sidebar
        orgs={orgs}
        activeOrg={activeOrg}
        onSwitchOrg={switchOrg}
        mobileOpen={mobileMenuOpen}
        onCloseMobile={() => setMobileMenuOpen(false)}
      />
      <div className="main-content-wrapper">
        <Navbar
          activeOrg={activeOrg}
          onToggleMobileMenu={() => setMobileMenuOpen(o => !o)}
        />
        <main style={{ flex: 1 }}>
          <Routes>
            <Route path="/" element={<Navigate to="/dashboard" replace />} />
            <Route path="/dashboard" element={
              <ProtectedRoute><DashboardPage /></ProtectedRoute>
            } />
            <Route path="/projects" element={
              <ProtectedRoute><ProjectsPage /></ProtectedRoute>
            } />
            <Route path="/projects/:projectId" element={
              <ProtectedRoute><ProjectDetailPage /></ProtectedRoute>
            } />
            <Route path="/activity" element={
              <ProtectedRoute><ActivityPage /></ProtectedRoute>
            } />
            <Route path="/collaboration" element={
              <ProtectedRoute><CollaborationPage /></ProtectedRoute>
            } />
            <Route path="/blockchain" element={
              <ProtectedRoute><BlockchainPage /></ProtectedRoute>
            } />
            <Route path="/settings" element={
              <ProtectedRoute><SettingsPage onOrgsChanged={refreshOrgs} /></ProtectedRoute>
            } />
            <Route path="/admin" element={
              <ProtectedRoute adminOnly><AdminPage /></ProtectedRoute>
            } />
            <Route path="/accept-invitation" element={<AcceptInvitationPage />} />
            <Route path="/login" element={<Navigate to="/dashboard" replace />} />
            <Route path="/register" element={<Navigate to="/dashboard" replace />} />
            <Route path="*" element={<Navigate to="/dashboard" replace />} />
          </Routes>
        </main>
      </div>
    </div>
  );
}

export default function App() {
  return (
    <AuthProvider>
      <AppLayout />
    </AuthProvider>
  );
}
