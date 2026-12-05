# ProjectPulse — Free Public Deployment Guide ($0 / No Credit Card)

This guide explains how to deploy the complete **ProjectPulse** web application (React Frontend + Spring Boot Backend + WebSocket Real-Time Chat + Persistent MySQL-Compatible Database) using **genuinely free hosting services that require NO credit card and do NOT expire after 30 days**.

> **Why automated deployment was not executed directly from this machine:**  
> Reliable cloud deployment requires connecting your own GitHub repository and creating free accounts on the hosting providers below (none are pre-authenticated on this machine, and `git` / cloud CLIs are not installed locally). Rather than using a trial or exposing your personal computer, follow these verified steps below.

---

## Architecture & Verified Free Stack ($0/month)

| Layer | Provider (Free Tier) | Verified Limits & Notes | Card Required? |
|---|---|---|---|
| **Database** | **TiDB Cloud Starter** | MySQL 8 compatible, **5 GiB** persistent storage, **50M RUs/month**, never expires when spending limit = $0. *(Note: Aiven retired its free MySQL tier in Nov 2026; Render Postgres expires after 30 days.)* | **No** |
| **Backend API + WebSockets** | **Render Hobby ($0)** | Dockerized Java 21 Spring Boot, **750 free hours/month**, 512 MB RAM, HTTPS + WebSockets (`/ws/chat/{projectId}`). Spins down after 15 min idle (~50s cold start). | **No** |
| **Frontend SPA** | **Vercel Hobby ($0)** *(or Netlify)* | Global HTTPS CDN for Vite/React SPA, custom environment variables (`VITE_API_BASE_URL`), auto-deploy from GitHub. | **No** |
| **Desktop Tracking Agent** | **Member Local Machine** | Runs locally (`java -jar projectpulse-desktop-agent-1.0.0.jar`) and points to your live `https://...onrender.com` backend URL. | **N/A** |

---

## Step 1 — Push ProjectPulse to GitHub (Private or Public Repo)

1. Ensure `.env` and any `*.properties` files containing tokens are **NOT** committed (already excluded in `.gitignore`).
2. Create a new GitHub repository (e.g. `projectpulse`).
3. Upload or push the contents of `Desktop/Major project/ProjectPulse/` so `backend/`, `frontend/`, `desktop-agent/`, and `render.yaml` are at the repository root.

---

## Step 2 — Create Free Persistent Database (TiDB Cloud Starter)

1. Go to [https://tidbcloud.com](https://tidbcloud.com) and sign up for free (GitHub or Google login).
2. Click **Create Cluster** → Select **Starter (Serverless)** → Keep **Spending Limit = $0** (ensures no credit card is ever needed).
3. Choose a region close to your Render backend (e.g. **AWS us-east-1** or **ap-southeast-1**).
4. In the cluster overview, click **Connect**:
   - Create a database password and save it safely.
   - Note your **Host** (e.g. `gateway01.us-east-1.prod.aws.tidbcloud.com`), **Port** (`4000`), and **Username** (e.g. `2abcXYZ.root`).
5. Open TiDB Cloud's **SQL Editor** (or Chat2Query) and create the database:
   ```sql
   CREATE DATABASE IF NOT EXISTS projectpulse_db;
   ```
   *(Flyway will automatically create all 12 tables when the Spring Boot backend boots for the first time.)*

---

## Step 3 — Deploy Spring Boot Backend on Render (Free Docker Service)

The repository already includes [`backend/Dockerfile`](backend/Dockerfile), [`backend/src/main/resources/application-prod.yml`](backend/src/main/resources/application-prod.yml), and [`render.yaml`](render.yaml).

1. Go to [https://render.com](https://render.com) and sign up using your GitHub account (no credit card required).
2. Click **New +** → **Web Service** → Connect your `projectpulse` GitHub repository.
3. Configure:
   - **Name:** `projectpulse-backend`
   - **Root Directory:** `backend`
   - **Runtime:** `Docker` (automatically uses `backend/Dockerfile`)
   - **Instance Type:** `Free ($0 / month)`
4. Add **Environment Variables** in Render (do NOT commit these to GitHub):
   - `SPRING_PROFILES_ACTIVE` = `prod`
   - `JWT_SECRET` = *(generate a strong random 64-character hex string)*
   - `DB_URL` = `jdbc:mysql://<TIDB_HOST>:4000/projectpulse_db?sslMode=VERIFY_IDENTITY&useSSL=true&requireSSL=true&serverTimezone=UTC` *(or `?useSSL=true&requireSSL=true&serverTimezone=UTC`)*
   - `DB_USER` = `<your TiDB Cloud username>`
   - `DB_PASSWORD` = `<your TiDB Cloud password>`
   - `CORS_ALLOWED_ORIGIN_PATTERNS` = `https://your-app-name.vercel.app` *(update this right after Step 4!)*
   - `FABRIC_ENABLED` = `false`
   - `SWAGGER_ENABLED` = `false`
5. Click **Create Web Service**. Wait ~3–5 minutes for the Docker build and Flyway migration.
6. Verify your backend is live by opening:
   `https://<your-render-service>.onrender.com/api/health`
   It should return `{"success":true,"data":{"status":"UP",...}}`.

---

## Step 4 — Deploy React Frontend on Vercel (Free)

The repository already includes [`frontend/vercel.json`](frontend/vercel.json) (and [`frontend/netlify.toml`](frontend/netlify.toml) if using Netlify).

1. Go to [https://vercel.com](https://vercel.com) and sign in with GitHub (no credit card required).
2. Click **Add New…** → **Project** → Import your `projectpulse` repository.
3. Configure:
   - **Root Directory:** `frontend`
   - **Framework Preset:** `Vite`
   - **Build Command:** `npm run build`
   - **Output Directory:** `dist`
4. Add **Environment Variable**:
   - `VITE_API_BASE_URL` = `https://<your-render-service>.onrender.com`
5. Click **Deploy**. Vercel will generate your public URL, e.g.:
   `https://projectpulse-demo.vercel.app`
6. **Important:** Copy your exact Vercel URL and set it in Render's `CORS_ALLOWED_ORIGIN_PATTERNS` environment variable (e.g. `https://projectpulse-demo.vercel.app`), then let Render redeploy once.

---

## Step 5 — Connecting Team Members' Desktop Agents to the Public Backend

Because browsers cannot silently access local source folders on users' PCs, each team member runs the **ProjectPulse Desktop Agent** on their own computer and points it to your deployed Render backend URL:

1. Share `desktop-agent/target/projectpulse-desktop-agent-1.0.0.jar` with your team (requires Java 21 JRE/JDK).
2. Launch the agent:
   ```bash
   java -jar projectpulse-desktop-agent-1.0.0.jar
   ```
3. In the Desktop Agent window:
   - **Server:** `https://<your-render-service>.onrender.com`
   - **Email / Password:** Each team member signs in with **their own** ProjectPulse account credentials.
   - **Workspace & Project:** Select the shared Organization and assigned Project.
   - **Folder:** Click **Browse...** to select the local project folder.
   - Check the **explicit consent checkbox** and click **Start Tracking**.
4. Create, edit, rename, or delete test files inside that folder. Within ~3 seconds, metadata events appear on the live web dashboard for all authorized project members!

---

## Step 6 — Important Production & Free-Tier Disclosures

1. **Cold Starts on Render Free Tier:** After 15 minutes with no requests, Render spins down the backend container. The very first request after an idle period takes ~40–60 seconds while the JVM restarts; subsequent requests are fast. During a faculty demonstration, open the site 1–2 minutes beforehand to wake the backend.
2. **H2 Console Disabled in Production:** Under `SPRING_PROFILES_ACTIVE=prod`, `/h2-console`, demo seed data, and default admin credentials are disabled for security. The first user who registers creates their organization directly.
3. **Hyperledger Fabric Notice:** Hosted free tiers do not run Docker peer networks. Blockchain status in `prod` accurately shows `LOCAL_SHA256_ONLY` (local cryptographic hash verification active, distributed Fabric ledger offline).

