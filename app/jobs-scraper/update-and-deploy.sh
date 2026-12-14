#!/bin/bash
# Daily FormMitra jobs update: scrape official sources, validate, deploy feed.
# Any failure exits before deploy, leaving the previous good feed live.
set -euo pipefail
cd "$(dirname "$0")/.."

python3 jobs-scraper/scrape_jobs.py --write
python3 -m json.tool data/jobs.json >/dev/null
python3 -m json.tool data-host/public/jobs.json >/dev/null
cmp data/jobs.json data-host/public/jobs.json

CF="$HOME/workspace/tools/cloudflare/node_modules/.bin/cf"
cd data-host
"$CF" deploy public
echo "FormMitra jobs feed deployed: https://formmitra-data.saptarshi0333.workers.dev/jobs.json"
