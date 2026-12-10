# SentinelAI — Smart Bank Surveillance & Theft Detection

SentinelAI monitors an ESP32-CAM MJPEG video feed (or runs in interactive simulated mode), detects people with OpenCV HOG, tracks unauthorized entries into a restricted zone and loitering duration, calculates a live risk score (0–100%), and logs incidents to PostgreSQL.

## Project Structure

- `src/sentinelai/SentinelDashboard.java` — Java Swing desktop application (Eclipse / local Windows GUI).
- `src/sentinelai/SentinelServer.java` — Headless HTTP, REST API, and MJPEG server for Docker.
- `src/sentinelai/RiskEngine.java` — Shared risk scoring, zone breach, and loitering state machine.
- `src/sentinelai/IncidentRepository.java` — PostgreSQL persistence layer.
- `src/sentinelai/OpenCVSupport.java` — OpenCV loader and HOG people detector.
- `docs/` — Static web dashboard deployed to GitHub Pages (`https://yogash0606-eng.github.io/sentinelai/`).
- `Dockerfile` & `docker-compose.yml` — Containerized Java 25 server + PostgreSQL 16 stack.
- `.github/workflows/` — CI, Docker/GHCR build, and GitHub Pages deployment workflows.

## Run with Docker

```bash
cp .env.example .env
docker compose up --build
```

Then open [http://localhost:8080](http://localhost:8080) to view the dashboard, MJPEG stream (`/stream`), and API (`/api/status`, `/api/incidents`).

### Environment Variables

| Variable | Default | Description |
| --- | --- | --- |
| `PORT` | `8080` | HTTP server port |
| `SENTINEL_STREAM_URL` | `http://192.168.4.1/stream` | ESP32-CAM MJPEG stream URL |
| `SENTINEL_DEMO_MODE` | `true` | Simulated surveillance feed when camera is unavailable |
| `SENTINEL_DB_URL` | `jdbc:postgresql://localhost:5432/sentinelai_db` | PostgreSQL JDBC URL |
| `SENTINEL_DB_USER` | `postgres` | PostgreSQL username |
| `SENTINEL_DB_PASS` | *(empty)* | PostgreSQL password |

## GitHub Pages (`*.github.io`)

The `docs/` folder is a static web dashboard that works standalone in **Browser Demo** mode on GitHub Pages and can also connect to a running Docker backend via **Docker Backend** mode.

To enable GitHub Pages on the repository:
1. Open **Settings → Pages** on `yogash0606-eng/sentinelai`.
2. Under **Build and deployment**, select **GitHub Actions** (or **Deploy from a branch** → `main` / `/docs`).
3. Visit `https://yogash0606-eng.github.io/sentinelai/`.
