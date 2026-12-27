# EcoGrid — Municipal Waste Operations

A full-stack **Smart Waste Management & Civic Operations Platform** built for Bengaluru municipal workflows with **Vue 3**, **Tailwind CSS v4**, **Three.js**, **MapLibre GL**, **Spring Boot 3.5**, **MongoDB**, and **Redis**.

EcoGrid connects citizens, sanitation crews, canteen staff, and operations admins in one platform—supporting duplicate complaint merging, overflow prediction, photo-verified cleanups with server-side GPS geofencing, an interactive **3D Virtual City digital twin**, and an atomic **Green Points** rewards system.

---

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
- **Server-side atomic ledger (`PointLedger`)** preventing double spending or double redemption.
- **Earning rules:** `+10 pts` for verified primary report, `+3 pts` for merged duplicate reporters, max 3 rewarded reports/user/day, reversals on admin rejection.
- **Spending & Redemption:** Balance, ledger history, badges, monthly department leaderboard (display names only), one-time redemption codes + QR codes expiring in 24 hours (auto-refund if expired).
- **Canteen Portal (`/canteen`):** Admin-provisioned `CANTEEN` role to verify and redeem customer codes atomically.

### 4. Liquid-Glass Authentication
- Full-bleed **Vidhana Soudha, Bengaluru** hero background across both `/login` and `/register` with prominent **EcoGrid** branding and frosted liquid-glass cards.

---

## Demo Accounts

Pre-seeded automatically on startup for Bengaluru demo scenarios:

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
- **Java 17+** & Maven Wrapper (`mvnw` / `mvnw.cmd`)
- **Node.js 20+** & npm
- **MongoDB** running on `localhost:27017`
- **Redis** running on `localhost:6379` *(optional in dev; falls back when unavailable)*

### 1. Start the Backend (Spring Boot)
Set the required environment variables (placeholders are fine for local form login without Google OAuth):

```powershell
# Windows PowerShell
$env:GOOGLE_CLIENT_ID = "local-dev-client-id"
$env:GOOGLE_CLIENT_SECRET = "local-dev-client-secret"
$env:APP_FRONTEND_URL = "http://localhost:5173"
.\mvnw.cmd spring-boot:run
```

```bash
# macOS / Linux
export GOOGLE_CLIENT_ID="local-dev-client-id"
export GOOGLE_CLIENT_SECRET="local-dev-client-secret"
export APP_FRONTEND_URL="http://localhost:5173"
./mvnw spring-boot:run
```
Backend starts at **`http://localhost:8080`**.

### 2. Start the Frontend (Vue 3 / Vite)
```bash
cd frontend
npm install
npm run dev
```
Frontend starts at **`http://localhost:5173`**.

### 3. Production Build
```bash
cd frontend
npm run build
```
Vite compiles static assets directly into `src/main/resources/static/` (do not hand-edit generated static files).

---

## Automated Testing (E2E)

```bash
# Build frontend into static resources first
cd frontend && npm run build && cd ..

# Run Selenium E2E tests (requires Chrome + MongoDB)
./mvnw test -Dtest=UserWorkflowE2ETest
```

---

## Google OAuth2 Setup

1. Create an OAuth 2.0 Web Client ID in [Google Cloud Console](https://console.cloud.google.com/).
2. Add redirect URI: `http://localhost:8080/login/oauth2/code/google`
3. Export `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET` before running the backend.

---

## Team

- **Rana Harshit Kumar Singh** — `1RN25CY090`
- **Yograj D** — `1RN25CY122`
- **Prince Prajapat** — `1RN25CY085`
- **Sagar Shreyash** — `1RN25CY097`
- **Ojash Aanand** — `1RN25CY069`
- **Pandurang Joshi** — `1RN25CY070`
