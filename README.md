# ROADWATCH 2.0

Intelligent Android Cockpit for real-time pothole awareness, AWS S3 cloud hazard sync, 3-route AI comparison, and 50 m voice warnings.

## Key Features
- **AWS S3 Cloud Pothole Sync & Offline Fallback:** Fetches `hazard.json` from AWS S3 on launch (`CloudHazardService` / `CloudHazardRepository`), caches locally in `SharedPreferences`, and falls back to 10 verified Coimbatore road coordinates (`CoimbatoreSampleHazards`).
- **Sensor Upload Support:** Built-in HTTPS `POST` integration with AWS Lambda Function URL to append newly detected potholes directly into S3 `hazard.json`.
- **3-Route Possibilities + On-Device AI Best Model:** Queries OSRM for up to 3 alternative routes and runs `AiRouteAnalyzer` (weighting pothole risk 55%, distance 25%, duration 20%) to highlight **Minimum Potholes**, **Minimal Distance**, and **AI Best Choice**.
- **Round Pothole Symbols:** Severity-coded circular markers rendered on MapLibre (`HazardMapRenderer`) and legend (`HazardLegend`).
- **50 m Voice Warnings:** Offline Android Text-to-Speech triggers a single spoken warning when approaching within `<= 50 m` of a pothole (`VoiceAnnouncementTracker`).

## Project Structure
- `roadwatch/` — Android Studio Jetpack Compose + MapLibre project (`com.roadwatch.cockpit`)
- `roadwatch/aws/hazards.json` — Coimbatore sample pothole dataset for AWS S3
- `ROADWATCH_2.0_User_Guide.pdf` — Phone installation & user guide
- `ROADWATCH_2.0_Software_Hardware_Guide.pdf` — Software architecture & ESP32 hardware integration guide

## Build & Unit Tests
```powershell
cd roadwatch
.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon
```
