# FormMitra

**Exact-size exam form photos and signatures, plus Sarkari job alerts — in one free Android app.**

FormMitra prepares photos and signatures at the exact pixel size, KB range and DPI Indian application portals ask for, and tracks government job notices with official application links.

- Website & download: https://formmitra-app.pages.dev/
- Documentation: https://formmitra-app.pages.dev/docs.html
- Current release: Android v2.3
- Developer: Saptarshi Ghosh

## Features

- 31 exam presets (SSC, WBPSC/WBCS, WBSSC SLST, WBBPE Primary TET, WB Police, Kolkata Police, WBHRB, WBSEDCL, ICDS, IBPS/SBI, UPSC, RRB, NTA, Passport, PAN, Custom) — every value editable
- Exact pixel + KB fitting with DPI metadata and a validation screen
- In-app camera, aspect-locked crop, background whitening, signature cleaning
- Sticky search and filters in Form Tools and Jobs
- Sarkari jobs dashboard: closing-soon list, category chart, bookmarks, job-card bell alerts, branded new-job/last-date notification popups, official apply links
- Private by design: photo/signature processing is on-device and never uploaded

## Repository layout

- `app/` — Android app (Kotlin, built with aapt2 + Kotlin compiler + d8, no Gradle)
- `app/jobs-scraper/` — daily official-source jobs checker
- `website/` — Vite + React + TypeScript + Tailwind landing site and docs

## Building the app

Requires an Android SDK (platform 34, build-tools 34) and JDK. Signing credentials are read from the environment and are never stored in this repo:

```bash
cd app
FORMMITRA_KS_PASS='your-keystore-password' bash build.sh
```

## Building the website

```bash
cd website
npm install
npm run build
```

## Honesty notes

- Always verify dimensions, KB limits, dates and eligibility against your current official notification; specifications change between cycles.
- Where an official notice gives only centimetres or KB, the preset's pixel canvas is labelled an editable starting value.
- Job listings link to official websites only. FormMitra never charges money and never submits applications on your behalf.
