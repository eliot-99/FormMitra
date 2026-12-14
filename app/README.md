# FormMitra — exact form photo & signature maker

Native Kotlin Android app. Pick an exam preset, crop your photo/signature,
and get a file with **exact pixels** fitted **inside the exact KB range** —
Photo/signature processing is on-device and nothing is uploaded; internet is only for the official jobs feed.

## Features
- 31 presets including custom: SSC, WBPSC/WBCS/Miscellaneous/Clerkship,
  WBSSC SLST combined photo + signature, WBBPE Primary TET/Primary Teacher,
  WB Police, Kolkata Police, WBHRB, WBSEDCL, ICDS Paschim Bardhaman,
  IBPS/SBI (photo, signature, thumb, declaration), UPSC
  (photo.jpg / signature.jpg), RRB, NTA NEET/JEE, Indian Passport and PAN
- Aspect-locked crop: drag, pinch-zoom, rotate 90°, face guide for photos
- Brightness/contrast, whiten background (photo), signature clean with
  strength slider (paper → pure white, ink stays dark)
- Exact KB engine: JPEG quality binary search; if the file is below the
  minimum KB it is padded with JPEG COM segments (ignored by decoders)
  up into the window. Byte window satisfies both KB conventions
  (min×1024 … max×1000)
- DPI metadata written into JPG (JFIF) and PNG (pHYs)
- JPG or PNG output, PASS/FAIL validation screen (dimensions, KB, format, DPI)
- Save to Pictures/FormMitra, share, history of made files
- Share an image into FormMitra from any app
- In-app Camera2 preview/capture (no external camera intent), front/back
  switch, orientation correction and gallery fallback
- First-open permission onboarding for camera/notifications; no broad
  photo-library permission is requested (system picker only)
- Custom rounded dropdown matching the split-button width; no legacy
  Android PopupMenu
- Photo/signature processing stays on-device; INTERNET is only for the
  official jobs feed

## Preset sources (checked 14–15 Dec 2026)
Specs change every cycle; the app lets you edit every number before making
the file. Always confirm against your own notification.

| Preset | Spec used | Source |
|---|---|---|
| SSC signature | 709×236 px (6×2 cm @300dpi), 10–20 KB JPG; photo live-captured | SSC CGL 2026 notice (ssc.gov.in, 21 May 2026) para 9.6 |
| WBPSC photo / signature | 138×177 px, editable 20–100 KB / 138×59 px, stricter editable 10–20 KB | Official guideline: photo within 3.5×4.5 cm, within 100 DPI, JPEG, max 100 KB, no minimum stated; signature cap conflict 20 vs 100 KB, so stricter window used (pscwbapplication.in/pdf18/Guidelines-PSC.pdf) |
| WBSSC SLST / Non-Teaching | One combined photo + signature JPG, editable 350×516 px canvas, 30–60 KB | Official WBSSC FAQ/recruitment page; no pixel dimensions stated (westbengalssc.com/otr/recruitment/) |
| WBBPE Primary TET / Primary Teacher | Photo editable 350×450 px, signature editable 350×100 px, both 5–100 KB | WBBPE notice index/checklist; no pixel dimensions found (wbbpe.wb.gov.in) |
| WB Police Constable / SI | 138×177 px 10–50 KB / 350×63 px 5–20 KB | WBPRB 2024 Information to Applicants (prb.wb.gov.in) |
| Kolkata Police Constable / SI / Sergeant | 138×177 px 10–50 KB / 350×63 px 5–20 KB | WBPRB Kolkata Police 2024 and SI/Sergeant 2023 notices (prb.wb.gov.in) |
| WBHRB health | Editable 350×450 / 350×100 px, 5–2000 KB starting window | Advertisements state passport photo/full signature and a documents max-2 MB clause, but no separate dimensions/KB; check live portal (hrb.wb.gov.in) |
| WBSEDCL | Photo 413×531 px (3.5×4.5 cm @300 DPI), signature editable 709×236 px, both 80–200 KB | WBSEDCL Notification MPP/2025/04 (wbsedcl.in careers) |
| ICDS Anganwadi, Paschim Bardhaman | 180×230 px 25–50 KB / 160×70 px 10–20 KB | District/project notices dated 21 Aug 2024; not a verified statewide rule |
| IBPS/SBI photo | 200×230 px, 20–50 KB | IBPS CRP PO/MT-XVI notification Annexure III (ibps.in) |
| IBPS/SBI signature | 140×60 px, 10–20 KB, not capitals | IBPS Annexure III |
| IBPS thumb | 240×240 px @200dpi, 20–50 KB | IBPS Annexure III |
| IBPS declaration | 800×400 px @200dpi, 50–100 KB | IBPS Annexure III |
| UPSC photo | 600×600 px (no px set officially), 20–200 KB, named photo.jpg, face ≥75% | UPSC Instructions for Uploading Photo & Signature (upsconline.nic.in, 4 Feb 2026) |
| UPSC signature | 400×400 px (350–500 allowed), 20–100 KB, named signature.jpg, sign 3 times | UPSC upload instructions |
| RRB signature | 280×160 px (min 140×60), 30–49 KB; photo live-captured | RRB CEN 06/2026 & 07/2026 para 14.4–14.5 |
| NTA NEET/JEE photo | 350×450 px (no px set officially), 10–200 KB, face 80% | NEET (UG) 2026 / JEE (Main) 2027 Information Bulletins (NTA) |
| NTA signature | 300×100 px, 10–100 KB | NTA bulletins |
| NEET fingers+thumbs | 800×600 px, 50–200 KB (satisfies both bulletin figures) | NEET (UG) 2026 bulletin |
| Indian Passport | 630×810 px, ≤250 KB, 35×45 mm, face 80–85% | Passport Seva ICAO photo guidelines (passportindia.gov.in) |
| PAN photo | 197×276 px (2.5×3.5 cm @200dpi), ≤20 KB | Protean (NSDL) DSC scanning specs — strictest limit |
| PAN signature | 354×157 px (4.5×2 cm @200dpi), ≤10 KB | Protean DSC scanning specs — strictest limit |

## Build
`bash build.sh` — aapt2 + Kotlin compiler + d8, no Gradle.
Requires the local JDK + Android SDK under `~/workspace/tools/android-build`.

## Tests
- Robolectric suite covers every non-custom preset's exact dimensions/KB
  window plus dropdown, permission onboarding, in-app camera screen,
  output-spec alignment, jobs and history UI.
- `python3 -m unittest discover -s jobs-scraper/tests -v` — scraper
  candidate/date/fee/dedupe/expiry/validation and preset-link tests.
- `test/TestEngine.java` — runs the actual compiled Kotlin padding/DPI
  functions; padded JPG/PNG verified decodable with correct DPI.
- Robolectric screenshots are in `qa/`; they are not real-phone proof.

## Limitations (honest)
- Whiten-background is a light-background cleanup, not AI background removal.
  A busy/dark background will not become studio white.
- Presets are only as current as the notices above; portals can change
  limits — edit the numbers in the editor when your notice differs.
- V2.1 camera/dropdown/permission changes still need Gurudev's real-phone
  install test; Robolectric has no real camera preview.
- CameraX libraries are not linked: the manual aapt2/Kotlin/d8 build has no
  Gradle/AndroidX dependency graph, so V2.1 uses Android Camera2 directly
  for the in-app preview/capture.
- Panchayat/WBPRMS was not added as a preset because no official upload
  specification was verified; use Custom size from the actual notice.
- Final user logo integrated (icon, splash, header, website); green fringe cleaned, trimmed.

## Sarkari Jobs (v1.1, 14 Dec 2026)

- Bottom navigation: **Jobs / Form Tools / History**.
- 11 real notifications researched 14 Dec 2026 (WBPSC LDA 270, Veterinary
  Pharmacist 100, Veterinary Officer 237, Audit & Accounts 20; SSC Stenographer
  Grade C LDCE 320 departmental; Punjab & Sind Bank SO 171; SBI Rajbhasha
  Adhikari 21; SBI DGM Incident Response 1; Kolkata Police Constable
  ex-servicemen contractual 1; WB Police Driver contractual 4; RRB CEN 09/2026
  correction window). SSC GD 2026-27 was deliberately NOT listed: no verified
  official notification found, only conflicting third-party claims.
- Every job links only to the official apply/official website, shows last-date
  countdown, posts, qualification, fee and advertisement number, and carries a
  verify-on-official-notice disclaimer.
- Category filter (West Bengal/SSC/Bank/Railway/Police/Saved), qualification
  filter, search, bookmark (local), bell alert on each job card, branded
  new-job notification popups from a background feed check (about every
  6 hours, silent first baseline, duplicates suppressed), last-date-change
  notifications for saved/alert jobs with the reminder moved automatically,
  and a closing reminder notification 2 days before last
  date at 9 AM (local AlarmManager, no server), and linked photo/signature
  preset buttons on the detail screen.
- Feed: `data/jobs.json`, hosted at
  https://formmitra-data.saptarshi0333.workers.dev/jobs.json (Cloudflare
  Workers static assets, project `formmitra-data`). App fetches it on opening
  Jobs + manual Refresh, caches it on-device, and falls back to the bundled
  copy offline. To update: edit `data/jobs.json`, copy to
  `data-host/public/jobs.json`, run `cf deploy public` inside `data-host/`
  (cf CLI from `~/workspace/tools/cloudflare/node_modules/.bin/cf`).
  A `formmitra-data` Pages project was also created but is unused.
- Privacy change: app now has INTERNET permission ONLY to fetch the jobs feed.
  Photo/signature processing remains fully on-device, nothing is uploaded.
  Header badge now reads "PHOTO: NO UPLOAD" instead of "100% OFFLINE".
- Daily official-source scraper: `jobs-scraper/` polls WBPSC, SSC, IBPS,
  SBI, RRB Kolkata, WBPRB, Kolkata Police, WBSSC and WBBPE; WBHRB remains
  discovery-skipped until its exact listing path is verified. Candidates
  publish only after an official notice yields a future last date and feed
  validation passes. Ambiguous items go to the review report, never the feed.
- Cron `formmitra-jobs-daily-update` runs the write/deploy script daily at
  about 07:52 IST.
