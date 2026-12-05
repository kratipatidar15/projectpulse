# ProjectPulse — Session Handover Document

**Workspace Root:** `C:\Users\krati\OneDrive\Desktop\Major project\ProjectPulse`  
**Date:** December 5, 2026  
**Status:** **Production-Ready, Audited & Verified**

---

## 1. Executive Summary

ProjectPulse underwent a full end-to-end production-readiness audit, bug-fix pass, and multi-user verification:
- **Backend**: **46 / 46** automated tests pass (29 unit tests + 16 MockMvc E2E scenarios + 1 live Tomcat WebSocket test). Packaged at `backend/target/projectpulse-backend-1.0.0.jar`.
- **Desktop Agent**: **9 / 9** automated tests pass (including `CREATE`/`MODIFY`/`DELETE`/`RENAME` WatchService detection, ignore filters, offline queue persistence, and token non-persistence). Packaged at `desktop-agent/target/projectpulse-desktop-agent-1.0.0.jar`.
- **Frontend**: Vite production build passes (**105 modules, 0 errors**) with responsive mobile drawer, live WebSocket chat, synced REST endpoints, and configurable `VITE_API_BASE_URL`.
- **Free Deployment**: Assessed current free tiers (Aiven MySQL free tier retired Nov 2026; Render Postgres expires in 30 days) and configured the application for **TiDB Cloud Starter ($0, persistent MySQL-compatible) + Render Hobby ($0 Docker backend) + Vercel ($0 React SPA)** in [`DEPLOYMENT_GUIDE.md`](DEPLOYMENT_GUIDE.md).

---

## 2. Key Fixes Delivered in Final Audit

1. **Multi-User & Pending Invite Flow**:
   - Fixed `AuthService.register` so pre-invited users (created with empty password hash by `OrganizationService.inviteMember`) can register and activate into their invited organization.
   - Added `PUT /api/organizations/{orgId}` and `PATCH /api/organizations/{orgId}/members/{userId}/role`, plus cascade cleanup of `ProjectMember` rows on `removeMember`.
   - Scoped `ProjectService.getOrganizationProjects` so regular `MEMBER` / `VIEWER` users only see projects they are assigned to.
   - Enforced `validateProjectWriteAccess` so `VIEWER` users cannot ingest activities, send chat, post notes, or post status updates.
   - Added `DELETE /api/projects/{projectId}` and `PATCH /api/projects/{projectId}/members/{userId}/role`.
2. **Real-Time WebSocket Chat**:
   - Implemented `ChatWebSocketHub`, `ChatWebSocketEndpoint` (`/ws/chat/{projectId}?token=JWT`), and `WebSocketRegistrationConfig` using Jakarta WebSocket (`tomcat-embed-websocket`), with JWT & project-access checks on connect.
   - Fixed double message reversal and `userFullName` attribution in `CollaborationPage.jsx`.
3. **Security & Production Profiles**:
   - Disabled H2 console and demo seeding in `application.yml` / `application-prod.yml` (kept in `application-dev.yml` for local dev).
   - Removed hardcoded admin credentials from `LoginPage.jsx` and `AgentMainWindow.java`.
   - Enforced suspended-user JWT rejection in `JwtAuthenticationFilter`.
   - Prevented cross-user device hijacking in `DeviceService` & `ActivityService`.
   - Replaced lazy `Organization` entity serialization in `AdminService.getAllOrganizations` with `AdminOrgResponse` DTO and wired `AuditService` across auth, org, project, and admin actions.
4. **Frontend API & UI Fixes**:
   - Fixed `ActivityResponse` username field (`userFullName`) in `DashboardPage.jsx`, `ActivityPage.jsx`, and `ProjectDetailPage.jsx`.
   - Fixed `ActivityPage.jsx` date filters (`startDate` / `endDate` ISO UTC timestamps) and added text search.
   - Fixed `BlockchainPage.jsx` and `ProjectDetailPage.jsx` verification DTO fields (`status`, `anchoredHash`, `recalculatedHash`, `transactionId`, `anchoringMode`, `ledgerAnchored`) and removed broken `blockchainApi.anchor()`.
   - Fixed `adminApi.suspendUser` / `activateUser` endpoints (`PATCH /api/admin/users/{id}/status`).
   - Added `SettingsPage.jsx` organization creation, invite role selector, org role change/remove controls, and responsive mobile CSS.
5. **Desktop Agent Upgrades**:
   - Added multi-organization workspace selector in `AgentMainWindow.java` and `--org-id=` support in `AgentApp.java`.
   - Added explicit folder monitoring consent checkbox (GUI) and confirmation prompt (CLI).
   - Added same-directory `RENAME` correlation in `FileSystemWatcherService.java`.

---

## 3. Running Locally (One-Click)

- Double-click `scripts\start-all.bat` (or run `.\ProjectPulse\scripts\start-all.ps1`) to launch Backend (`:8080`), Frontend (`:5173`), and Desktop Agent GUI.
- See [`DEPLOYMENT_GUIDE.md`](DEPLOYMENT_GUIDE.md) to deploy publicly for **$0 (no credit card)**.
