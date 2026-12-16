import React, { useEffect, useState } from 'react';
import { useLocation, useNavigate, Link } from 'react-router-dom';
import { orgApi, authApi } from '../api';
import { useAuth } from '../context/AuthContext';

export default function AcceptInvitationPage() {
  const { isAuthenticated, user, switchOrg } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  const token = new URLSearchParams(location.search).get('token');

  const [invitation, setInvitation] = useState(null);
  const [loading, setLoading] = useState(true);
  const [accepting, setAccepting] = useState(false);
  const [error, setError] = useState('');
  const [success, setSuccess] = useState('');

  useEffect(() => {
    if (!token) {
      setError('Invitation token is missing.');
      setLoading(false);
      return;
    }
    orgApi.previewInvitation(token)
      .then(r => setInvitation(r.data))
      .catch(e => setError(e.message || 'Invalid or expired invitation.'))
      .finally(() => setLoading(false));
  }, [token]);

  const handleAccept = async () => {
    setAccepting(true);
    setError('');
    try {
      const resp = await orgApi.acceptInvitation(token);
      const inv = resp.data;
      const sw = await authApi.switchOrg(inv.organizationId);
      switchOrg(sw.data);
      setSuccess(`Joined ${inv.organizationName}! Redirecting to dashboard…`);
      setTimeout(() => navigate('/dashboard', { replace: true }), 1000);
    } catch (e) {
      setError(e.message);
    } finally {
      setAccepting(false);
    }
  };

  const redirectParam = encodeURIComponent(`/accept-invitation?token=${token || ''}`);
  const emailParam = encodeURIComponent(invitation?.email || '');

  return (
    <div style={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 20 }}>
      <div className="glass-card" style={{ width: '100%', maxWidth: 480, padding: 32 }}>
        <div style={{ textAlign: 'center', marginBottom: 24 }}>
          <h1 style={{ fontSize: '1.6rem', fontWeight: 800, marginBottom: 6 }}>ProjectPulse Invitation</h1>
          <p style={{ color: 'var(--text-secondary)', fontSize: '0.88rem' }}>Organization Workspace Invitation</p>
        </div>

        {loading ? (
          <div style={{ textAlign: 'center', padding: 24, color: 'var(--text-muted)' }}>Loading invitation details…</div>
        ) : error && !invitation ? (
          <div style={{ background: 'rgba(239,68,68,0.12)', border: '1px solid rgba(239,68,68,0.4)', borderRadius: 8, padding: 14, color: '#f87171', fontSize: '0.88rem' }}>
            {error}
          </div>
        ) : invitation ? (
          <div>
            <div style={{ background: 'rgba(255,255,255,0.03)', border: '1px solid var(--border-subtle)', borderRadius: 10, padding: 16, marginBottom: 20, fontSize: '0.88rem', lineHeight: 1.7 }}>
              <div><strong>Workspace:</strong> {invitation.organizationName}</div>
              <div><strong>Invited By:</strong> {invitation.invitedByName} ({invitation.invitedByEmail})</div>
              <div><strong>Invited Email:</strong> {invitation.email}</div>
              <div><strong>Assigned Role:</strong> <span className="code-pill">{invitation.role}</span></div>
              <div><strong>Status:</strong> <span className="badge badge-pending">{invitation.status}</span></div>
            </div>

            {error && (
              <div style={{ background: 'rgba(239,68,68,0.12)', border: '1px solid rgba(239,68,68,0.4)', borderRadius: 8, padding: 12, marginBottom: 16, color: '#f87171', fontSize: '0.85rem' }}>
                {error}
              </div>
            )}
            {success && (
              <div style={{ background: 'rgba(16,185,129,0.12)', border: '1px solid rgba(16,185,129,0.4)', borderRadius: 8, padding: 12, marginBottom: 16, color: '#34d399', fontSize: '0.85rem' }}>
                ✅ {success}
              </div>
            )}

            {invitation.status !== 'PENDING' ? (
              <div style={{ textAlign: 'center', color: 'var(--text-muted)', fontSize: '0.88rem' }}>
                This invitation is <strong>{invitation.status}</strong> and can no longer be accepted.
              </div>
            ) : isAuthenticated ? (
              <div>
                <p style={{ fontSize: '0.82rem', color: 'var(--text-secondary)', marginBottom: 14 }}>
                  Signed in as <strong>{user?.email}</strong>
                </p>
                <button className="btn btn-primary" style={{ width: '100%' }} onClick={handleAccept} disabled={accepting}>
                  {accepting ? 'Accepting…' : `Accept & Join ${invitation.organizationName}`}
                </button>
              </div>
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
                <Link to={`/login?redirect=${redirectParam}`} className="btn btn-primary" style={{ textAlign: 'center' }}>
                  Sign In to Accept Invitation
                </Link>
                <Link to={`/register?email=${emailParam}&redirect=${redirectParam}`} className="btn btn-secondary" style={{ textAlign: 'center' }}>
                  Create New Account ({invitation.email})
                </Link>
              </div>
            )}
          </div>
        ) : null}
      </div>
    </div>
  );
}
