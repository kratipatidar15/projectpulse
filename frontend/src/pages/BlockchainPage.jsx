import React, { useState, useEffect, useCallback } from 'react';
import { useAuth } from '../context/AuthContext';
import { projectApi, activityApi, blockchainApi } from '../api';

function VerificationBadge({ status }) {
  const map = {
    VERIFIED: { cls: 'badge-verified', icon: '✅', label: 'Verified' },
    MISMATCHED: { cls: 'badge-mismatched', icon: '❌', label: 'Mismatch' },
    PENDING: { cls: 'badge-pending', icon: '⏳', label: 'Pending' },
    UNAVAILABLE: { cls: 'badge-unavailable', icon: '⛔', label: 'Unavailable' },
  };
  const info = map[status] || map.UNAVAILABLE;
  return <span className={`badge ${info.cls}`}>{info.icon} {info.label}</span>;
}

export default function BlockchainPage() {
  const { activeOrg } = useAuth();
  const [projects, setProjects] = useState([]);
  const [selectedProject, setSelectedProject] = useState(null);
  const [activities, setActivities] = useState([]);
  const [blockchainRecords, setBlockchainRecords] = useState({});
  const [networkStatus, setNetworkStatus] = useState(null);
  const [loading, setLoading] = useState(false);
  const [verifying, setVerifying] = useState({});
  const [error, setError] = useState('');

  useEffect(() => {
    blockchainApi.status()
      .then(r => setNetworkStatus(r.data))
      .catch(() => {});
  }, []);

  useEffect(() => {
    if (!activeOrg?.id) return;
    setSelectedProject(null);
    setActivities([]);
    projectApi.list(activeOrg.id)
      .then(r => {
        const projs = r.data?.content || r.data || [];
        const active = projs.filter(p => p.status === 'ACTIVE');
        setProjects(active);
        if (active.length > 0) setSelectedProject(active[0]);
      })
      .catch(e => setError(e.message));
  }, [activeOrg?.id]);

  const loadActivities = useCallback(async () => {
    if (!selectedProject || !activeOrg?.id) return;
    setLoading(true);
    setError('');
    try {
      const resp = await activityApi.list(activeOrg.id, selectedProject.id, { page: 0, size: 30 });
      const acts = resp.data?.content || resp.data || [];
      setActivities(acts);

      const records = {};
      await Promise.all(acts.slice(0, 20).map(async (act) => {
        try {
          const r = await blockchainApi.getRecord(act.id);
          records[act.id] = r.data;
        } catch {
          records[act.id] = null;
        }
      }));
      setBlockchainRecords(records);
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  }, [selectedProject, activeOrg?.id]);

  useEffect(() => { loadActivities(); }, [loadActivities]);

  const handleVerify = async (activityId) => {
    setVerifying(v => ({ ...v, [activityId]: true }));
    setError('');
    try {
      const r = await blockchainApi.verify(activityId);
      setBlockchainRecords(prev => ({ ...prev, [activityId]: r.data }));
    } catch (e) {
      setError(e.message);
    } finally {
      setVerifying(v => ({ ...v, [activityId]: false }));
    }
  };

  const getStatus = (r) => r?.status || r?.anchoringStatus || 'UNAVAILABLE';

  const stats = {
    total: activities.length,
    verified: Object.values(blockchainRecords).filter(r => getStatus(r) === 'VERIFIED').length,
    mismatched: Object.values(blockchainRecords).filter(r => getStatus(r) === 'MISMATCHED').length,
    ledgerAnchored: Object.values(blockchainRecords).filter(r => r?.ledgerAnchored === true).length,
  };

  if (!activeOrg) {
    return <div className="page-container"><div className="glass-card" style={{ textAlign: 'center', padding: 48 }}><p style={{ color: 'var(--text-secondary)' }}>Select an organization first.</p></div></div>;
  }

  return (
    <div className="page-container">
      <div style={{ marginBottom: 24 }}>
        <h2 style={{ fontSize: '1.4rem', fontWeight: 800, marginBottom: 4 }}>🔗 Cryptographic & Blockchain Verification</h2>
        <p style={{ color: 'var(--text-secondary)', fontSize: '0.875rem' }}>
          Deterministic SHA-256 payload integrity verification and Hyperledger Fabric ledger status.
        </p>
      </div>

      {/* Honest Network Status Banner */}
      <div style={{
        background: networkStatus?.connected ? 'rgba(16,185,129,0.09)' : 'rgba(245,158,11,0.08)',
        border: `1px solid ${networkStatus?.connected ? 'rgba(16,185,129,0.35)' : 'rgba(245,158,11,0.35)'}`,
        borderRadius: 10, padding: '12px 18px', marginBottom: 24, fontSize: '0.85rem',
        color: networkStatus?.connected ? '#6ee7b7' : '#fcd34d'
      }}>
        {networkStatus?.connected ? (
          <>✅ <strong>Hyperledger Fabric Connected:</strong> Channel <code>{networkStatus.channel}</code> / Chaincode <code>{networkStatus.chaincode}</code> is active.</>
        ) : (
          <>⚠️ <strong>Local SHA-256 Mode (Fabric Ledger Offline):</strong> {networkStatus?.message || 'Hyperledger Fabric peer network is offline. SHA-256 hashes are computed and verified locally against stored anchors; distributed ledger consensus is unavailable until an external Fabric network is connected.'}</>
        )}
      </div>

      {/* Stats */}
      <div className="grid-cols-4" style={{ marginBottom: 24 }}>
        <div className="glass-card" style={{ textAlign: 'center', padding: 18 }}>
          <div style={{ fontSize: '2rem', fontWeight: 800, color: 'var(--primary-light)' }}>{stats.total}</div>
          <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>Total Activities</div>
        </div>
        <div className="glass-card" style={{ textAlign: 'center', padding: 18 }}>
          <div style={{ fontSize: '2rem', fontWeight: 800, color: 'var(--success)' }}>{stats.verified}</div>
          <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>SHA-256 Integrity Verified</div>
        </div>
        <div className="glass-card" style={{ textAlign: 'center', padding: 18 }}>
          <div style={{ fontSize: '2rem', fontWeight: 800, color: 'var(--info)' }}>{stats.ledgerAnchored}</div>
          <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>Committed on Fabric Ledger</div>
        </div>
        <div className="glass-card" style={{ textAlign: 'center', padding: 18 }}>
          <div style={{ fontSize: '2rem', fontWeight: 800, color: stats.mismatched > 0 ? 'var(--danger)' : 'var(--text-muted)' }}>{stats.mismatched}</div>
          <div style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>Tamper Mismatches</div>
        </div>
      </div>

      {/* Project selector */}
      {projects.length > 0 && (
        <div style={{ marginBottom: 16, display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
          <label style={{ fontSize: '0.85rem', color: 'var(--text-secondary)', fontWeight: 600 }}>Project:</label>
          <select className="form-select" style={{ width: 240, fontSize: '0.85rem', padding: '7px 10px' }}
            value={selectedProject?.id || ''} onChange={e => setSelectedProject(projects.find(p => p.id === Number(e.target.value)))}>
            {projects.map(p => <option key={p.id} value={p.id}>{p.name}</option>)}
          </select>
        </div>
      )}

      {error && (
        <div style={{ background: 'rgba(239,68,68,0.12)', border: '1px solid rgba(239,68,68,0.4)', borderRadius: 10, padding: '12px 18px', marginBottom: 16, color: '#f87171' }}>
          ⚠️ {error}
        </div>
      )}

      <div className="glass-card">
        <div className="flex-between" style={{ marginBottom: 16 }}>
          <h3 style={{ fontSize: '1rem', fontWeight: 700 }}>Activity Integrity Records</h3>
          <span style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>
            {activities.length} events · {selectedProject?.name || 'No project'}
          </span>
        </div>

        {loading ? (
          <div style={{ textAlign: 'center', padding: '50px 0', color: 'var(--text-muted)' }}>Loading records…</div>
        ) : activities.length === 0 ? (
          <div style={{ textAlign: 'center', padding: '50px 0', color: 'var(--text-muted)' }}>
            <div style={{ fontSize: 40, marginBottom: 12 }}>🔍</div>
            <p>No activity events to verify. Start the Desktop Agent to begin tracking.</p>
          </div>
        ) : (
          <div className="table-responsive">
            <table className="pulse-table">
              <thead>
                <tr>
                  <th>Activity</th>
                  <th>File</th>
                  <th>Timestamp</th>
                  <th>SHA-256 Hash</th>
                  <th>Anchoring Mode</th>
                  <th>Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {activities.map(act => {
                  const record = blockchainRecords[act.id];
                  const status = getStatus(record);
                  const digest = record?.anchoredHash || record?.recalculatedHash || act.payloadHash;
                  return (
                    <tr key={act.id}>
                      <td>
                        <span className={`badge badge-${act.eventType?.toLowerCase()}`}>{act.eventType}</span>
                      </td>
                      <td style={{ maxWidth: 200 }}>
                        <div style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap', fontSize: '0.83rem' }} title={act.filePath}>
                          {act.filePath?.split(/[\\/]/).pop()}
                        </div>
                      </td>
                      <td style={{ fontSize: '0.8rem', whiteSpace: 'nowrap' }}>
                        {act.eventTimestamp ? new Date(act.eventTimestamp).toLocaleString() : '—'}
                      </td>
                      <td>
                        {digest ? (
                          <span className="code-pill" style={{ fontSize: '0.7rem' }} title={digest}>
                            {digest.slice(0, 12)}…
                          </span>
                        ) : (
                          <span style={{ color: 'var(--text-muted)', fontSize: '0.8rem' }}>Not hashed</span>
                        )}
                      </td>
                      <td style={{ fontSize: '0.76rem', color: 'var(--text-secondary)' }}>
                        {record?.ledgerAnchored ? 'Hyperledger Fabric' : 'Local SHA-256'}
                      </td>
                      <td><VerificationBadge status={status} /></td>
                      <td>
                        <button className="btn btn-secondary btn-sm" style={{ fontSize: '0.72rem' }}
                          onClick={() => handleVerify(act.id)} disabled={verifying[act.id]}>
                          {verifying[act.id] ? '…' : '🔍 Verify'}
                        </button>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
