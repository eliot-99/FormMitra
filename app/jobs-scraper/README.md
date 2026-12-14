# FormMitra official jobs scraper

Daily, official-source-only job discovery for the FormMitra feed.

## Sources

WBPSC, SSC, IBPS, SBI Careers, RRB Kolkata, WBPRB, Kolkata Police,
WBSSC and WBBPE are configured in `sources.json`. WBHRB is present but
marked `needsDiscovery` because its exact listing path was not verified;
it is skipped safely until that path is pinned from the official homepage.

## Safety rules

- Listing rows are only candidates. Nothing is published from a headline alone.
- The official PDF/notice must be fetched and `pdftotext` must extract a
  valid future last date.
- Unknown/expired dates, failed PDFs and ambiguous notices go to
  `state/report-YYYY-MM-DD.json` under `review`; they are never invented.
- Dedupe key: source + normalised advertisement/CEN/CRP/memo number,
  falling back to source + title + last date.
- Expired jobs are removed from the open feed. Curated existing jobs are
  preserved and refreshed by matching official discoveries.
- Robots.txt is checked per origin; one poll per source per run, honest
  user-agent, delay between fetches, one retry on transient connection
  failure, per-request timeout and a global deadline, no captcha/login/
  apply-portal scraping.
- WBSSC is a combined photo + signature preset; scraper jobs link to that
  single preset rather than inventing separate photo/signature files.

## Commands

```bash
# Unit tests (fixtures only, no network)
python3 -m unittest discover -s jobs-scraper/tests -v

# Dry run: fetch official listings/notices, write only the review report
python3 jobs-scraper/scrape_jobs.py

# One source
python3 jobs-scraper/scrape_jobs.py --source wbpsc

# Bounded dry run used for V2.1 verification
python3 jobs-scraper/scrape_jobs.py --max-candidates 2 --delay 0.3 \
  --timeout 12 --deadline 180

# Write the validated feed after reviewing the dry-run report
python3 jobs-scraper/scrape_jobs.py --write

# Write + deploy the jobs feed worker
bash jobs-scraper/update-and-deploy.sh
```

The live feed is
`https://formmitra-data.saptarshi0333.workers.dev/jobs.json`.
`update-and-deploy.sh` runs the scraper with `--write`, validates the JSON,
then deploys `data-host/public` with the local Cloudflare CLI. If scraping
or validation fails, it exits before deploying, so the previous good feed
stays live.
