# ProjectPulse — Development Checklist & Roadmap

Last Updated: December 5, 2026

## 1. Core Platform Capabilities

- [x] **Authentication & User Management**
  - [x] User registration with BCrypt password hashing
  - [x] Pre-invited user account activation during registration (`AuthService.register`)
  - [x] JWT token generation, validation, and suspended-user revocation (`JwtAuthenticationFilter`)
  - [x] User profile retrieval (`/api/auth/me`)
  - [x] Multi-tenant organization switching (`/api/auth/switch-org/{orgId}`)
  - [x] No hardcoded credentials in frontend login or desktop agent GUI

- [x] **Organizations & Multi-Tenancy**
  - [x] Organization creation upon registration and from Settings UI
  - [x] Organization update (`PUT /api/organizations/{orgId}`)
  - [x] Organization member invitations with role selection (`PROJECT_ADMIN`, `MEMBER`, `VIEWER`)
  - [x] Organization member role updates (`PATCH /api/organizations/{orgId}/members/{userId}/role`)
  - [x] Organization member removal (`DELETE /api/organizations/{orgId}/members/{userId}`) with cascade cleanup of project memberships
  - [x] Multi-tenant data isolation verified across organizations and projects

- [x] **Projects & Teams**
  - [x] Project creation, editing, archiving, and deletion (`DELETE /api/projects/{projectId}`)
  - [x] Scoped project listing (regular `MEMBER` / `VIEWER` users see only assigned projects)
  - [x] Project member assignment, role updates (`PATCH /api/projects/{projectId}/members/{userId}/role`), and removal
  - [x] Read-only `VIEWER` enforcement on activity ingestion, chat, notes, and status updates

- [x] **Desktop Tracking Agent**
  - [x] Cross-platform Java 21 filesystem watcher using NIO `WatchService`
  - [x] Real-time file creation, modification, deletion, and same-directory rename (`RENAME`) detection
  - [x] Ignore patterns for `.git`, `node_modules`, `target`, `.idea`, build artifacts
  - [x] Strict privacy enforcement (metadata only, zero file contents transmitted)
  - [x] Explicit user folder-monitoring consent checkbox (GUI) and prompt (CLI)
  - [x] Multi-organization workspace & project selector in Swing GUI and headless CLI
  - [x] Offline event queue with persistent disk buffering (`agent_queue.json`) and auto-retry
  - [x] Cross-user device hijacking prevention in `DeviceService` & `ActivityService`

- [x] **Activity Ingestion & Integrity**
  - [x] Batch ingestion endpoint (`/api/activities/batch`)
  - [x] Deduplication and idempotency on `(device_id, client_event_id)`
  - [x] Path traversal security defense against malicious paths
  - [x] Canonical SHA-256 activity hashing (`HashService`, epoch-second canonicalization)
  - [x] Date-range filtering (`startDate`/`endDate`), event type filtering, and search in `ActivityPage`

- [x] **Team Collaboration & Real-Time WebSocket Chat**
  - [x] Real-time project team chat via Jakarta WebSocket (`/ws/chat/{projectId}?token=...`) with JWT & project access validation
  - [x] Persistent chat history in database (`messages` table), ordered chronologically
  - [x] Empty/blank message rejection (backend validation & UI guard)
  - [x] Collaborator notes linked to specific file activities (`userFullName` attribution)
  - [x] High-level project status updates (`userFullName` attribution)

- [x] **Blockchain Verification (Honest Status)**
  - [x] Go smart contract (`activitytracker.go`) and Fabric network scripts (`blockchain-network/`)
  - [x] Explicit distinction between `LOCAL_SHA256_ONLY` (`ledgerAnchored: false`) and `HYPERLEDGER_FABRIC` (`ledgerAnchored: true`)
  - [x] Project-level access enforcement on `/api/blockchain/verify/{activityId}`
  - [x] Live `/api/blockchain/status` reporting in BlockchainPage & AdminPage

- [x] **Frontend Web Application & Responsiveness**
  - [x] React 18 SPA built with Vite 5 and responsive Glassmorphic CSS (desktop & mobile drawer)
  - [x] Environment-driven API & WebSocket URLs (`VITE_API_BASE_URL` in `client.js`)
  - [x] Live DB dashboard metrics via `/api/activities/stats` and `/api/blockchain/status`
  - [x] Fixed `userFullName` display across Dashboard, Activity Feed, and Project Detail
  - [x] Fixed Admin suspend/activate API (`PATCH /api/admin/users/{userId}/status`) and `AdminOrgResponse` DTO
  - [x] Active `AuditService` logging across auth, org, project, and admin actions

- [x] **Production Readiness & Free Deployment Config**
  - [x] Separate `dev` (`application-dev.yml`) and `prod` (`application-prod.yml`) profiles; H2 console and demo seed disabled in `prod`
  - [x] Configurable CORS (`CORS_ALLOWED_ORIGIN_PATTERNS`)
  - [x] `backend/Dockerfile`, `render.yaml`, `frontend/vercel.json`, `frontend/netlify.toml`, and `DEPLOYMENT_GUIDE.md`

---

## 2. Verification Status

- [x] **45 / 45** Backend unit & MockMvc E2E integration tests passing
- [x] **1 / 1** Live Tomcat + real WebSocket integration test (`LiveWebSocketAndServerTest`) passing
- [x] **9 / 9** Desktop agent tests passing + shaded JAR packaged
- [x] **105 / 105** Frontend Vite modules compiled with 0 errors
- [ ] **Public Cloud Deployment**: Stopped per strict deployment rules because no GitHub/TiDB Cloud/Render/Vercel accounts or CLIs are authenticated on this machine; complete free ($0, no credit card) manual guide provided in `DEPLOYMENT_GUIDE.md`.
