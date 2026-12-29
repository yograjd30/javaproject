# EcoGrid — Bengaluru waste operations prototype

**Turn repeated waste complaints into a single actionable cleanup task, then track the result from report to verification.**

EcoGrid is a full-stack student project that connects citizen reporting, a dispatcher, sanitation workers, and a canteen rewards portal. It demonstrates a civic-operations workflow using Vue, Spring Boot, MongoDB, Redis and an interactive 3D city view.

> **Demo, not a municipal deployment:** the initial data, bin readings, worker routes and 3D city are synthetic; the project is not connected to BBMP systems, live IoT sensors or real sanitation crews. The overflow forecast uses fill-rate extrapolation rather than a trained ML model.

## Start here: a 2-minute reviewer walkthrough

1. Run the [local demo](#quick-start-guide) and log in as `user1` (see demo accounts below).
2. Open the complaint form and submit a sample complaint with a mapped location and waste type. A second citizen submitting the same waste type within 50 m joins the open complaint instead of creating a separate task.
3. Log in as `admin`, filter the queue, inspect route details and assign a worker. Then open the 3D City / Overflow Prediction views to explore **simulated** operational data.
4. Log in as the assigned worker. To finish a geolocated complaint, provide an after-photo and GPS coordinates within 100 m of the complaint. Use a browser's test geolocation override for a simulated Bengaluru location if you are not physically there.
5. Log in as the reporting citizen to confirm or reopen the cleanup and inspect the Green Points history.

The code for these workflows is in [ComplaintService](src/main/java/com/waste/wastemanagement/service/ComplaintService.java), [BinService](src/main/java/com/waste/wastemanagement/service/BinService.java) and [RewardsService](src/main/java/com/waste/wastemanagement/service/RewardsService.java). The [architecture diagram](#system-architecture) and [project report](report/EcoGrid_Project_Report.pdf) provide additional context.

## Tech Stack

### Frontend
- **Framework:** Vue 3 (Composition API) + Vue Router
- **Build Tool:** Vite 8
- **Styling:** Tailwind CSS v4 (Warm ivory Light Mode & neutral-charcoal Dark Mode)
- **Typography:** `Manrope` (headings), `Inter` (body), `IBM Plex Mono` (tabular data)
- **Icons:** `lucide-vue-next`
- **Maps & 3D Visualization:**
  - **Three.js + OrbitControls** — Interactive 3D Virtual City Digital Twin
  - **MapLibre GL** — Real-world 3D Bengaluru map (OpenFreeMap Liberty tiles)
  - **Leaflet.js** — Worker GPS telemetry & route inspection
  - **SVG Isometric Topology** — Live sector graph view
- **QR Codes:** Local `qrcode` generation for coupon redemption

### Backend
- **Framework:** Spring Boot 3.5.9 (Java 17+)
- **Security:** Spring Security 6, Form Login & Google OAuth2 Client
- **Database:** MongoDB 7 (Spring Data MongoDB)
- **Cache & Sessions:** Redis 7 (Spring Data Redis, Spring Session)

---

## Key Features

### 1. Enterprise Operations Admin Portal
Organized with a **collapsible left sidebar** in operational order:
1. **Dashboard** — Color-coded KPI cards (`Total reports`, `Awaiting dispatch`, `Crew assigned`, `Resolved`) plus **Analytics Bento** panels (Resolution status ring, Waste stream mix, and Smart bin capacity profile labeled *Simulated*).
2. **Complaints** — Filterable queue (`All`, `New`, `Assigned`, `Cleaned`) with crew assignment, route inspection, and reject/point-reversal actions.
3. **City Map** — Switch seamlessly between:
   - **Virtual 3D City (Digital Twin):** 6×6 Bengaluru-inspired city grid with 4 realistic building archetypes, 2-lane roads, crosswalks, streetlights, central park pond with ripples, detailed 6-wheel sanitation trucks with instant lane-change passing, drone follow-cam → ground-level front-face arrival → 6s cleaning verification → Before/After card (`4.5s` hold) → return to drone view, **Full-screen mode**, **Light/Dark** toggle, and **Clear / Rain / Snow** weather seasons.
   - **Topology Map:** Interactive isometric zone graph with detail drawer.
   - **Real 3D Map:** MapLibre GL tilted 3D buildings with extruded fill-level bin columns and City Tour.
4. **Overflow Prediction** — Fill-rate history since last emptying, `"full in X hours"` forecast, 6-hour overflow alerts, and surge/empty simulation controls (*clearly labeled simulated*).
5. **Coupons & Costs** — Manage Green Points reward coupons/costs and create `CANTEEN` staff accounts.

### 2. Core Smart Waste Workflows (Parts 1–4)
- **Duplicate Report Merging:** Reports within **50 m** of an open task with the same `wasteType` merge automatically while preserving every reporter's access in *My complaints*, incrementing reporter count, and raising priority.
- **Overflow Prediction:** Tracks `BinReading` history per smart bin and flags bins projected to overflow within 6 hours.
- **Before & After Verification:** Workers must upload an after-photo **within 100 m** of the task (verified server-side). Citizens see side-by-side photos and can confirm or reopen with a reason.
- **3D City Map:** Lazy-loaded MapLibre GL view with WebGL fallback, reduced-motion awareness, and attribution.

### 3. Green Points Rewards & Canteen Portal
- **Server-side points ledger (`PointLedger`)** with guarded balance updates and redemption operations.
- **Earning rules:** `+10 pts` for verified primary report, `+3 pts` for merged duplicate reporters, max 3 rewarded reports/user/day, reversals on admin rejection.
- **Spending & Redemption:** Balance, ledger history, badges, monthly department leaderboard (display names only), one-time redemption codes + QR codes expiring in 24 hours (auto-refund if expired).
- **Canteen Portal (`/canteen`):** Admin-provisioned `CANTEEN` role to verify and redeem customer codes atomically.

### 4. Liquid-Glass Authentication
- Full-bleed **BBMP Headquarters, Bengaluru** HD hero background across both `/login` and `/register` with prominent **EcoGrid** branding and frosted liquid-glass cards.

---

## Demo Accounts

These intentionally public sample credentials are created only when demo seeding is explicitly enabled. Use them on a disposable local database, never in a public deployment:

| Role | Username | Password |
| :--- | :--- | :--- |
| **Admin** | `admin` | `admin123` |
| **Worker** | `worker1`, `worker2`, `worker3` | `worker123` |
| **Citizen** | `user1`, `priya.sharma`, `rahul.verma` | `user123` |
| **Canteen** | `canteen1` | `canteen123` |

---

## System Architecture

```mermaid
graph TD
    subgraph Client_Layer["Client Layer (Vue 3 SPA)"]
        VUE["Vue 3 + Vite 8 + Tailwind v4"]
        AUTH_UI["Liquid-Glass Auth (/login, /register)"]
        CITIZEN["Citizen Portal (/, /rewards)"]
        WORKER["Worker Portal (/worker)"]
        CANTEEN["Canteen Portal (/canteen)"]
        ADMIN["Admin Operations (/admin)"]
        THREE["Three.js Virtual City 3D"]
        MAPLIBRE["MapLibre GL 3D City Map"]
        LEAFLET["Leaflet.js Telemetry"]
    end

    subgraph Backend_Layer["Backend Layer (Spring Boot 3.5 / Java 17)"]
        SEC["Spring Security 6 + OAuth2"]
        API["REST Controllers (/api/**)"]
        SVCS["Complaint, Bin & Rewards Services"]
    end

    subgraph Data_Layer["Persistence & Cache"]
        MONGO["MongoDB 7 (users, complaints, bins, ledger, coupons)"]
        REDIS["Redis 7 (Sessions & Location Cache)"]
    end

    VUE --> AUTH_UI & CITIZEN & WORKER & CANTEEN & ADMIN
    ADMIN --> THREE & MAPLIBRE & LEAFLET
    VUE -->|JSON REST + Cookies| SEC
    SEC --> API --> SVCS
    SVCS <--> MONGO
    SVCS <--> REDIS
```

---

## Quick Start Guide

### Prerequisites

- Java 17+ (Maven is provided by the repository wrapper)
- Node.js 22.12+ or 24 LTS, npm
- Docker Compose for local MongoDB 7 and Redis 7, or equivalent local services on ports 27017 and 6379

Run from the repository root:

```bash
docker compose up -d
cd frontend && npm ci && npm run build && cd ..
```

### Start the backend and built frontend together

```bash
# Linux / macOS: form-login placeholders, no external OAuth credentials needed
export GOOGLE_CLIENT_ID=local-dev-client-id
export GOOGLE_CLIENT_SECRET=local-dev-client-secret
export APP_FRONTEND_URL=http://localhost:8080
export APP_DEMO_SEED_ENABLED=true
./mvnw spring-boot:run
```

```powershell
# Windows PowerShell
$env:GOOGLE_CLIENT_ID = "local-dev-client-id"
$env:GOOGLE_CLIENT_SECRET = "local-dev-client-secret"
$env:APP_FRONTEND_URL = "http://localhost:8080"
$env:APP_DEMO_SEED_ENABLED = "true"
.\mvnw.cmd spring-boot:run
```

Open **http://localhost:8080** and use a demo account. MongoDB and Redis are local; no real municipal services are contacted. The optional real-world map tiles and fonts require network access. Do not point the demo at a shared or production database.

For frontend development, use `cd frontend && npm run dev` and set `APP_FRONTEND_URL=http://localhost:5173` when starting the backend; Vite proxies API calls to port 8080. The production build writes generated files into `src/main/resources/static/`.

Stop the demo with Ctrl+C in the backend terminal and `docker compose down` from the repository root. Local test data persists in the named Docker volumes.

## Automated testing

The focused complaint-service unit suite uses mocked repositories: it does not need MongoDB, Redis, OAuth credentials or a browser.

```bash
./mvnw -Dtest=ComplaintServiceTest test
cd frontend && npm ci && npm run build
```

The separate Selenium browser suite requires Chrome, an isolated MongoDB and Redis, and a freshly built frontend. Tests recreate demo users, so never run them against shared or production data:

```bash
# Run from repository root after the local dependencies and frontend build are ready
./mvnw test -Dtest=UserWorkflowE2ETest
```

A CI workflow runs the focused backend tests and checks that the frontend production build succeeds. The Selenium suite is not part of that workflow.

## Scope & security limitations

- The server checks whether a worker is assigned to a task and validates finite coordinate ranges and a 100 m geofence. This verifies supplied coordinates, not the authenticity of the device location; GPS spoofing remains possible.
- Photo input is checked for an image data URL and size limit, not decoded for image authenticity. The demo is not a proof-of-cleanup certification system.
- Before a public deployment: implement CSRF tokens for session-cookie requests, secure HTTPS-only cookies, validate uploads, harden role provisioning and rate limits, and verify reward-ledger consistency under concurrent requests. Do not use the demo credentials.
- The local demo uses synthetic seeded accounts and data. No live municipal integration, adoption, measured impact or production security certification is claimed.

## Contributors

Use the repository's [commit history](https://github.com/yograjd30/javaproject/commits) to inspect authorship and the changes behind these workflows. This README describes project-level functionality; it does not assert an individual contribution that is not documented.

## Google OAuth2 Setup

1. Create an OAuth 2.0 Web Client ID in [Google Cloud Console](https://console.cloud.google.com/).
2. Add redirect URI: `http://localhost:8080/login/oauth2/code/google`
3. Export `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` before running the backend.

---
