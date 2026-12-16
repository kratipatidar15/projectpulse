import React, { useState, useEffect, useCallback } from 'react';
import { useLocation } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { authApi, orgApi } from '../api';
import { resolveApiOrigin } from '../api/client';

export default function SettingsPage({ onOrgsChanged }) {
  const { user, activeOrg, switchOrg } = useAuth();
  const location = useLocation();
  const [profile, setProfile] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [tab, setTab] = useState(() => {
    const q = new URLSearchParams(location.search).get('tab');
    return q === 'organization' || q === 'agent' ? q : 'profile';
  });

  useEffect(() => {
    const q = new URLSearchParams(location.search).get('tab');
    if (q === 'organization' || q === 'agent' || q === 'profile') {
      setTab(q);
    }
  }, [location.search]);

  // Create org form
  const [createOrgForm, setCreateOrgForm] = useState({ name: '', description: '' });
  const [creatingOrg, setCreatingOrg] = useState(false);

  // Org invite & member management
  const [inviteEmail, setInviteEmail] = useState('');
  const [inviteRole, setInviteRole] = useState('MEMBER');
  const [orgMembers, setOrgMembers] = useState([]);
  const [invitations, setInvitations] = useState([]);
  const [orgSaving, setOrgSaving] = useState(false);
  const [orgError, setOrgError] = useState('');
  const [orgSuccess, setOrgSuccess] = useState('');

  const loadProfile = useCallback(() => {
    authApi.me()
      .then(r => setProfile(r.data))
      .catch(e => setError(e.message))
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => { loadProfile(); }, [loadProfile]);

  const resolvedOrgId = activeOrg?.id || profile?.organizations?.[0]?.id;
  const resolvedOrgName = activeOrg?.name || profile?.organizations?.[0]?.name || 'Active Workspace';

  const loadOrgMembers = useCallback(() => {
    if (!resolvedOrgId) return;
    orgApi.members(resolvedOrgId)
      .then(r => setOrgMembers(r.data?.content || r.data || []))
      .catch(e => setOrgError(e.message));
    orgApi.invitations(resolvedOrgId)
      .then(r => setInvitations(r.data || []))
      .catch(() => setInvitations([]));
  }, [resolvedOrgId]);

  useEffect(() => {
    if (tab === 'organization') {
      loadOrgMembers();
    }
  }, [tab, loadOrgMembers]);

  const activeOrgMeta = profile?.organizations?.find(o => Number(o.id) === Number(resolvedOrgId));
  const isOwner = activeOrgMeta?.role === 'ORGANIZATION_OWNER' || user?.systemRole === 'PLATFORM_ADMIN';

  const handleCreateOrg = async (e) => {
    e.preventDefault();
    setCreatingOrg(true);
    setOrgError('');
    setOrgSuccess('');
    try {
      const resp = await orgApi.create(createOrgForm);
      const createdOrg = resp.data;
      setCreateOrgForm({ name: '', description: '' });
      const sw = await authApi.switchOrg(createdOrg.id);
      switchOrg(sw.data);
      loadProfile();
      if (onOrgsChanged) onOrgsChanged();
      setOrgSuccess(`Created and switched to "${createdOrg.name}".`);
    } catch (err) {
      setOrgError(err.message);
    } finally {
      setCreatingOrg(false);
    }
  };

  const handleDirectAdd = async (e) => {
    e.preventDefault();
    if (!resolvedOrgId || !inviteEmail) return;
    setOrgSaving(true);
    setOrgError('');
    setOrgSuccess('');
    try {
      await orgApi.addMember(resolvedOrgId, { email: inviteEmail, role: inviteRole });
      setOrgSuccess(`Added ${inviteEmail} directly to ${activeOrg?.name || 'organization'} as ${inviteRole}.`);
      setInviteEmail('');
      loadOrgMembers();
    } catch (e) {
      setOrgError(e.message);
    } finally {
      setOrgSaving(false);
    }
  };

  const handleInvite = async (e) => {
    if (e) e.preventDefault();
    if (!resolvedOrgId || !inviteEmail) return;
    setOrgSaving(true);
    setOrgError('');
    setOrgSuccess('');
    try {
      const resp = await orgApi.sendInvitation(resolvedOrgId, { email: inviteEmail, role: inviteRole });
      setOrgSuccess(resp.message || `Invitation created for ${inviteEmail}.`);
      setInviteEmail('');
      loadOrgMembers();
    } catch (e) {
      setOrgError(e.message);
    } finally {
      setOrgSaving(false);
    }
  };

  const handleResendInvitation = async (invId) => {
    setOrgError('');
    setOrgSuccess('');
    try {
      const resp = await orgApi.resendInvitation(resolvedOrgId, invId);
      setOrgSuccess(resp.message || 'Invitation resent.');
      loadOrgMembers();
    } catch (e) {
      setOrgError(e.message);
    }
  };

  const handleCancelInvitation = async (invId) => {
    if (!confirm('Cancel this pending invitation?')) return;
    setOrgError('');
    setOrgSuccess('');
    try {
      await orgApi.cancelInvitation(resolvedOrgId, invId);
      setOrgSuccess('Invitation cancelled.');
      loadOrgMembers();
    } catch (e) {
      setOrgError(e.message);
    }
  };

  const handleRoleChange = async (userId, newRole) => {
    setOrgError('');
    setOrgSuccess('');
    try {
      await orgApi.updateRole(resolvedOrgId, userId, newRole);
      setOrgMembers(mems => mems.map(m => (m.userId || m.id) === userId ? { ...m, role: newRole } : m));
      setOrgSuccess('Member role updated.');
    } catch (e) {
      setOrgError(e.message);
    }
  };

  const handleRemoveMember = async (userId, name) => {
    if (!confirm(`Remove ${name} from ${resolvedOrgName}?`)) return;
    setOrgError('');
    setOrgSuccess('');
    try {
      await orgApi.removeMember(resolvedOrgId, userId);
      setOrgMembers(mems => mems.filter(m => (m.userId || m.id) !== userId));
      setOrgSuccess(`Removed ${name} from organization.`);
    } catch (e) {
      setOrgError(e.message);
    }
  };

  const roleColors = { ORGANIZATION_OWNER: 'badge-verified', PROJECT_ADMIN: 'badge-pending', MEMBER: 'badge-modify', VIEWER: 'badge-unavailable' };
  const liveBackendUrl = resolveApiOrigin() || 'http://localhost:8080';

  return (
    <div className="page-container">
      <h2 style={{ fontSize: '1.4rem', fontWeight: 800, marginBottom: 24 }}>Settings</h2>

      <div style={{ display: 'flex', gap: 4, marginBottom: 24, background: 'rgba(255,255,255,0.03)', borderRadius: 10, padding: 4, width: 'fit-content', border: '1px solid var(--border-subtle)', flexWrap: 'wrap' }}>
        {[
          { id: 'profile', label: '👤 Profile' },
          { id: 'organization', label: '🏢 Organization' },
          { id: 'agent', label: '🖥️ Desktop Agent' },
        ].map(t => (
          <button key={t.id} onClick={() => setTab(t.id)} style={{
            padding: '7px 18px', borderRadius: 8, border: 'none', cursor: 'pointer',
            background: tab === t.id ? 'var(--primary)' : 'transparent',
            color: tab === t.id ? '#fff' : 'var(--text-secondary)',
            fontWeight: 600, fontSize: '0.875rem', transition: 'all 0.15s'
          }}>{t.label}</button>
        ))}
      </div>

      {tab === 'profile' && (
        <div className="glass-card" style={{ maxWidth: 600 }}>
          <h3 style={{ fontSize: '1rem', fontWeight: 700, marginBottom: 20 }}>Account Profile</h3>
          {loading ? (
            <div style={{ color: 'var(--text-muted)' }}>Loading…</div>
          ) : error ? (
            <div style={{ color: '#f87171' }}>{error}</div>
          ) : profile ? (
            <>
              <div style={{ display: 'flex', alignItems: 'center', gap: 16, marginBottom: 24, padding: '18px', background: 'rgba(255,255,255,0.03)', borderRadius: 10 }}>
                <div className="user-avatar" style={{ width: 56, height: 56, fontSize: '1.4rem' }}>
                  {profile.fullName?.charAt(0)?.toUpperCase()}
                </div>
                <div>
                  <div style={{ fontWeight: 700, fontSize: '1.1rem' }}>{profile.fullName}</div>
                  <div style={{ color: 'var(--text-secondary)', fontSize: '0.88rem' }}>{profile.email}</div>
                  <span className={`badge ${profile.systemRole === 'PLATFORM_ADMIN' ? 'badge-mismatched' : 'badge-pending'}`} style={{ marginTop: 6, display: 'inline-flex' }}>
                    {profile.systemRole}
                  </span>
                </div>
              </div>
              <div>
                <div style={{ fontSize: '0.85rem', color: 'var(--text-muted)', fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.05em', marginBottom: 10 }}>
                  Organizations
                </div>
                {(profile.organizations || []).map(org => (
                  <div key={org.id} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '10px 14px', background: 'rgba(255,255,255,0.03)', borderRadius: 8, marginBottom: 8, flexWrap: 'wrap' }}>
                    <span style={{ fontWeight: 600, flex: 1 }}>{org.name}</span>
                    <span className="code-pill" style={{ fontSize: '0.72rem' }}>{org.slug}</span>
                    <span className={`badge ${roleColors[org.role] || 'badge-unavailable'}`}>{org.role}</span>
                  </div>
                ))}
              </div>
              <div style={{ marginTop: 20, fontSize: '0.8rem', color: 'var(--text-muted)' }}>
                Member since: {profile.createdAt ? new Date(profile.createdAt).toLocaleDateString() : '—'}
              </div>
            </>
          ) : null}
        </div>
      )}

      {tab === 'organization' && (
        <div className="settings-org-grid">
          <div style={{ display: 'flex', flexDirection: 'column', gap: 20 }}>
            {resolvedOrgId && (
              <div className="glass-card">
                <h3 style={{ fontSize: '1rem', fontWeight: 700, marginBottom: 16 }}>Invite / Add Organization Member</h3>
                {orgError && <div style={{ color: '#f87171', marginBottom: 10, fontSize: '0.82rem' }}>{orgError}</div>}
                {orgSuccess && <div style={{ color: 'var(--success)', marginBottom: 10, fontSize: '0.82rem' }}>✅ {orgSuccess}</div>}
                <form onSubmit={handleDirectAdd}>
                  <div className="form-group">
                    <label className="form-label">Email Address</label>
                    <input type="email" className="form-input" placeholder="teammate@company.com"
                      value={inviteEmail} onChange={e => setInviteEmail(e.target.value)} required />
                  </div>
                  <div className="form-group">
                    <label className="form-label">Role</label>
                    <select className="form-select" value={inviteRole} onChange={e => setInviteRole(e.target.value)}>
                      <option value="MEMBER">MEMBER (Assigned projects only)</option>
                      <option value="PROJECT_ADMIN">PROJECT_ADMIN (Manage projects & invite)</option>
                      <option value="VIEWER">VIEWER (Read-only access)</option>
                    </select>
                  </div>
                  <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                    <button type="submit" className="btn btn-primary" style={{ flex: 1, minWidth: 150 }} disabled={orgSaving}>
                      {orgSaving ? 'Adding…' : 'Add Registered User'}
                    </button>
                    <button type="button" className="btn btn-secondary" style={{ flex: 1, minWidth: 150 }} disabled={orgSaving} onClick={handleInvite}>
                      Create Invite Link
                    </button>
                  </div>
                </form>
              </div>
            )}

            <div className="glass-card">
              <h3 style={{ fontSize: '1rem', fontWeight: 700, marginBottom: 16 }}>Create New Organization</h3>
              <form onSubmit={handleCreateOrg}>
                <div className="form-group">
                  <label className="form-label">Organization Name</label>
                  <input type="text" className="form-input" placeholder="Engineering Team"
                    value={createOrgForm.name} onChange={e => setCreateOrgForm(f => ({ ...f, name: e.target.value }))} required />
                </div>
                <div className="form-group">
                  <label className="form-label">Description (optional)</label>
                  <input type="text" className="form-input" placeholder="Workspace purpose"
                    value={createOrgForm.description} onChange={e => setCreateOrgForm(f => ({ ...f, description: e.target.value }))} />
                </div>
                <button type="submit" className="btn btn-secondary" style={{ width: '100%' }} disabled={creatingOrg}>
                  {creatingOrg ? 'Creating…' : '+ Create Workspace'}
                </button>
              </form>
            </div>
          </div>

          <div className="glass-card">
            <h3 style={{ fontSize: '1rem', fontWeight: 700, marginBottom: 16 }}>
              {resolvedOrgName} — Organization Members ({orgMembers.length})
            </h3>
            {orgMembers.length === 0 ? (
              <div style={{ color: 'var(--text-muted)', fontSize: '0.85rem' }}>No members loaded.</div>
            ) : (
              orgMembers.map(m => {
                const uid = m.userId || m.id;
                const isSelf = uid === user?.id;
                const isOrgOwnerRow = m.role === 'ORGANIZATION_OWNER';
                return (
                  <div key={uid} style={{ display: 'flex', alignItems: 'center', gap: 10, padding: '10px 0', borderBottom: '1px solid var(--border-subtle)', flexWrap: 'wrap' }}>
                    <div className="user-avatar" style={{ width: 32, height: 32, fontSize: '0.78rem' }}>
                      {m.userFullName?.charAt(0)?.toUpperCase() || 'U'}
                    </div>
                    <div style={{ flex: 1, minWidth: 140 }}>
                      <div style={{ fontWeight: 600, fontSize: '0.85rem' }}>
                        {m.userFullName} {isSelf && <span style={{ color: 'var(--text-muted)', fontSize: '0.72rem' }}>(You)</span>}
                      </div>
                      <div style={{ fontSize: '0.73rem', color: 'var(--text-muted)' }}>
                        {m.userEmail} {m.status === 'INVITED' ? '· Pending registration' : ''}
                      </div>
                    </div>
                    {isOwner && !isOrgOwnerRow ? (
                      <div style={{ display: 'flex', gap: 6, alignItems: 'center' }}>
                        <select
                          className="form-select"
                          style={{ width: 140, fontSize: '0.75rem', padding: '4px 6px' }}
                          value={m.role}
                          onChange={e => handleRoleChange(uid, e.target.value)}
                        >
                          <option value="PROJECT_ADMIN">PROJECT_ADMIN</option>
                          <option value="MEMBER">MEMBER</option>
                          <option value="VIEWER">VIEWER</option>
                        </select>
                        <button
                          type="button"
                          className="btn btn-danger btn-sm"
                          style={{ fontSize: '0.72rem', padding: '4px 8px' }}
                          onClick={() => handleRemoveMember(uid, m.userFullName || m.userEmail)}
                        >
                          Remove
                        </button>
                      </div>
                    ) : (
                      <span className={`badge ${roleColors[m.role] || 'badge-unavailable'}`}>{m.role}</span>
                    )}
                  </div>
                );
              })
            )}

            <h4 style={{ fontSize: '0.92rem', fontWeight: 700, marginTop: 22, marginBottom: 10 }}>
              Invitations ({invitations.length})
            </h4>
            {invitations.length === 0 ? (
              <div style={{ color: 'var(--text-muted)', fontSize: '0.82rem' }}>No invitations sent yet.</div>
            ) : (
              invitations.map(inv => (
                <div key={inv.id} style={{ display: 'flex', alignItems: 'center', gap: 8, padding: '8px 0', borderBottom: '1px solid var(--border-subtle)', flexWrap: 'wrap' }}>
                  <div style={{ flex: 1, minWidth: 150 }}>
                    <div style={{ fontWeight: 600, fontSize: '0.83rem' }}>{inv.email}</div>
                    <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
                      Role: {inv.role} · Expires: {inv.expiresAt ? new Date(inv.expiresAt).toLocaleDateString() : '—'}
                    </div>
                  </div>
                  <span className={`badge ${inv.status === 'ACCEPTED' ? 'badge-verified' : inv.status === 'PENDING' ? 'badge-pending' : 'badge-unavailable'}`}>
                    {inv.status}
                  </span>
                  {inv.status === 'PENDING' && inv.acceptUrl && (
                    <>
                      <button type="button" className="btn btn-secondary btn-sm" style={{ fontSize: '0.72rem', padding: '4px 8px' }}
                        onClick={() => {
                          navigator.clipboard.writeText(inv.acceptUrl);
                          setMsg(`Invitation link copied for ${inv.email}`);
                        }}>
                        Copy Link
                      </button>
                      <a
                        href={`https://wa.me/?text=${encodeURIComponent(`You're invited to join ${activeOrg?.name || 'our workspace'} on ProjectPulse as ${inv.role}. Accept here: ${inv.acceptUrl}`)}`}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="btn btn-secondary btn-sm"
                        style={{ fontSize: '0.72rem', padding: '4px 8px', textDecoration: 'none' }}>
                        WhatsApp
                      </a>
                    </>
                  )}
                  {(inv.status === 'PENDING' || inv.status === 'EXPIRED') && (
                    <button type="button" className="btn btn-secondary btn-sm" style={{ fontSize: '0.72rem', padding: '4px 8px' }}
                      onClick={() => handleResendInvitation(inv.id)}>
                      Resend
                    </button>
                  )}
                  {inv.status === 'PENDING' && (
                    <button type="button" className="btn btn-danger btn-sm" style={{ fontSize: '0.72rem', padding: '4px 8px' }}
                      onClick={() => handleCancelInvitation(inv.id)}>
                      Cancel
                    </button>
                  )}
                </div>
              ))
            )}
          </div>
        </div>
      )}

      {tab === 'agent' && (
        <div className="glass-card" style={{ maxWidth: 720 }}>
          <h3 style={{ fontSize: '1rem', fontWeight: 700, marginBottom: 20 }}>Desktop Tracking Agent Setup</h3>
          <div style={{ marginBottom: 20 }}>
            <p style={{ color: 'var(--text-secondary)', fontSize: '0.875rem', lineHeight: 1.7 }}>
              The ProjectPulse Desktop Agent runs on each team member's computer, monitors an explicitly authorized local folder,
              and sends filesystem metadata (relative path, size, event type, timestamp) to this backend.
              <strong> File contents are never read or uploaded.</strong>
            </p>
          </div>

          <div style={{ background: 'rgba(255,255,255,0.03)', borderRadius: 10, padding: 18, marginBottom: 16 }}>
            <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)', fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.05em', marginBottom: 10 }}>
              Step 1 — Server URL for Your Team
            </div>
            <div className="code-pill" style={{ display: 'block', padding: '10px 14px', fontSize: '0.8rem' }}>
              {liveBackendUrl}
            </div>
          </div>

          <div style={{ background: 'rgba(255,255,255,0.03)', borderRadius: 10, padding: 18, marginBottom: 16 }}>
            <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)', fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.05em', marginBottom: 10 }}>
              Step 2 — Build & Launch GUI Mode
            </div>
            <div className="code-pill" style={{ display: 'block', padding: '10px 14px', fontSize: '0.8rem', lineHeight: 1.6 }}>
              cd desktop-agent<br/>
              mvn package -DskipTests<br/>
              java -jar target/projectpulse-desktop-agent-1.0.0.jar
            </div>
          </div>

          <div style={{ background: 'rgba(255,255,255,0.03)', borderRadius: 10, padding: 18, marginBottom: 16 }}>
            <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)', fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.05em', marginBottom: 10 }}>
              Step 3 — Headless / CLI Mode
            </div>
            <div className="code-pill" style={{ display: 'block', padding: '10px 14px', fontSize: '0.8rem', lineHeight: 1.6, wordBreak: 'break-all' }}>
              java -jar target/projectpulse-desktop-agent-1.0.0.jar \<br/>
              &nbsp;&nbsp;--headless \<br/>
              &nbsp;&nbsp;--server={liveBackendUrl} \<br/>
              &nbsp;&nbsp;--dir=/path/to/your/project
            </div>
          </div>

          <div style={{ background: 'rgba(14,165,233,0.08)', border: '1px solid rgba(14,165,233,0.3)', borderRadius: 8, padding: '10px 14px', fontSize: '0.82rem', color: '#7dd3fc' }}>
            ℹ️ Sign in inside the Desktop Agent using your own ProjectPulse email and password, choose your Organization and Project, select a local folder, and grant monitoring consent.
          </div>
        </div>
      )}
    </div>
  );
}
