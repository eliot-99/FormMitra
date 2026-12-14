#!/usr/bin/env python3
"""FormMitra official-source jobs scraper.

Safety contract:
- Official listing pages only (sources.json).
- A candidate is published only after an official PDF/notice is fetched and
  text extraction supplies a valid future last date.
- Unknown dates, failed PDFs, expired notices and parser ambiguity go to the
  review report, never into jobs.json as invented/open jobs.
- Existing curated jobs are preserved and merged by stable dedupe keys.
- Expired jobs are removed from the open feed.
- Dry-run is the default; --write is required to replace feed files.
"""
from __future__ import annotations

import argparse
import dataclasses
import datetime as dt
import hashlib
import html
import json
import re
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import urllib.robotparser
from html.parser import HTMLParser
from pathlib import Path

ROOT = Path(__file__).resolve().parent
APP_ROOT = ROOT.parent
USER_AGENT = "FormMitraJobsBot/1.0 (+https://formmitra-app.pages.dev/docs.html; official notices only)"
IST = dt.timezone(dt.timedelta(hours=5, minutes=30))
ALLOWED_APPLY_HOSTS = {
    "psc.wb.gov.in", "ssc.gov.in", "ibps.in", "www.ibps.in", "ibpsreg.ibps.in",
    "sbi.bank.in", "recruitment.sbi.bank.in", "rrbapply.gov.in", "www.rrbapply.gov.in",
    "prb.wb.gov.in", "wbpolice.gov.in", "kolkatapolice.gov.in", "hrb.wb.gov.in",
    "www.hrb.wb.gov.in", "westbengalssc.com", "www.westbengalssc.com",
    "wbbpe.wb.gov.in", "rsb.wb.gov.in", "punjabandsind.bank.in",
}

MONTHS = {m: i for i, m in enumerate(
    ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"], 1)}


@dataclasses.dataclass
class Candidate:
    source_id: str
    title: str
    url: str
    context: str = ""
    classification: str = "candidate"


class LinkParser(HTMLParser):
    """Collect links with nearby row/block text without third-party parsers."""

    def __init__(self, base_url: str):
        super().__init__(convert_charrefs=True)
        self.base_url = base_url
        self.links: list[dict] = []
        self._href: str | None = None
        self._text: list[str] = []
        self._block_text: list[str] = []
        self._block_depth = 0
        self._recent: list[str] = []

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag in {"tr", "li", "article", "section", "div"}:
            if self._block_depth == 0:
                self._block_text = []
            self._block_depth += 1
        if tag == "a" and attrs.get("href"):
            self._href = urllib.parse.urljoin(self.base_url, attrs["href"])
            self._text = []

    def handle_data(self, data):
        text = " ".join(data.split())
        if not text:
            return
        self._recent.append(text)
        self._recent = self._recent[-80:]
        if self._block_depth:
            self._block_text.append(text)
        if self._href:
            self._text.append(text)

    def handle_endtag(self, tag):
        if tag == "a" and self._href:
            title = clean_text(" ".join(self._text))
            context = clean_text(" ".join(self._recent))[-1600:]
            if title or context:
                self.links.append({"title": title, "url": self._href, "context": context})
            self._href = None
            self._text = []
        if tag in {"tr", "li", "article", "section", "div"} and self._block_depth:
            self._block_depth -= 1


def clean_text(value: str) -> str:
    value = html.unescape(value or "")
    return re.sub(r"\s+", " ", value).strip(" \t\r\n-|")


def slugify(value: str, limit: int = 72) -> str:
    slug = re.sub(r"[^a-z0-9]+", "-", value.lower()).strip("-")
    return slug[:limit].strip("-") or "job"


def normalise_key(value: str) -> str:
    return re.sub(r"[^A-Z0-9]+", "", (value or "").upper())


def classify(source: dict, title: str, context: str) -> str:
    haystack = f"{title} {context}".lower()
    if any(term in haystack for term in source.get("exclude", [])):
        return "ignore"
    if any(term in haystack for term in [
            "corrigendum", "extension", "extended", "revised vacancy", "edit window"]):
        return "update"
    if any(term in haystack for term in ["indicative", "window notification", "upcoming"]):
        return "upcoming"
    if any(term in haystack for term in source.get("include", [])):
        return "candidate"
    return "ignore"


def relevant_context(context: str) -> str:
    """Keep only the latest listing entry in accumulated page context."""
    starts = [m.start() for m in re.finditer(
        r"\b(?:RECRUITMENT OF|ENGAGEMENT OF|DETAILED ADVERTISEMENT|INDICATIVE ADVERTISEMENT|NOTICE OF)\b",
        context, re.I)]
    return context[starts[-1]:] if starts else context[-700:]


def derive_title(title: str, context: str) -> str:
    if title.lower() not in {"download", "view", "view details", "get details",
                             "click here", "english", "hindi", "download advertisement"}:
        return title
    segment = relevant_context(context)
    segment = re.split(r"\bADVERTISEMENT NO\b", segment, flags=re.I)[0]
    return clean_text(segment)[-220:] or title


def extract_candidates(source: dict, payload: bytes, content_type: str) -> list[Candidate]:
    text = payload.decode("utf-8", "ignore")
    out: list[Candidate] = []
    if "json" in content_type or text.lstrip().startswith(("[", "{")):
        try:
            data = json.loads(text)
            rows = data if isinstance(data, list) else data.get("jobs", [])
            for row in rows:
                if not isinstance(row, dict):
                    continue
                title_obj = row.get("title", "")
                title = title_obj.get("rendered", "") if isinstance(title_obj, dict) else str(title_obj)
                content_obj = row.get("content", "")
                content = content_obj.get("rendered", "") if isinstance(content_obj, dict) else str(content_obj)
                pdfs = re.findall(r'href=["\']([^"\']+\.pdf[^"\']*)', content, re.I)
                url = urllib.parse.urljoin(source["url"], pdfs[0]) if pdfs else row.get("link", "")
                title = clean_text(re.sub(r"<[^>]+>", " ", title))
                context = clean_text(re.sub(r"<[^>]+>", " ", content))[:1000]
                kind = classify(source, title, context)
                if url and kind != "ignore":
                    out.append(Candidate(source["id"], title, url, context, kind))
            return dedupe_candidates(out)
        except Exception:
            pass
    parser = LinkParser(source["url"])
    parser.feed(text)
    for link in parser.links:
        context = relevant_context(link["context"])
        title = derive_title(link["title"], context) or context[:180]
        # Prefer PDF/detail links; navigation links rarely classify as jobs.
        kind = classify(source, title, context)
        if kind == "ignore":
            continue
        if not (".pdf" in link["url"].lower() or source["id"] in {"wbprb"}):
            continue
        out.append(Candidate(source["id"], clean_text(title), link["url"], context, kind))
    return dedupe_candidates(out)


def dedupe_candidates(candidates: list[Candidate]) -> list[Candidate]:
    seen: dict[str, Candidate] = {}
    for candidate in candidates:
        key = normalise_key(candidate.url) or normalise_key(candidate.title)
        seen.setdefault(key, candidate)
    return list(seen.values())


def parse_date(value: str) -> dt.date | None:
    value = clean_text(value).replace(",", " ")
    patterns = [
        r"(\d{4})-(\d{1,2})-(\d{1,2})",
        r"(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})",
        r"(\d{1,2})\s+([A-Za-z]{3,9})\s+(\d{4})",
        r"([A-Za-z]{3,9})\s+(\d{1,2})\s+(\d{4})",
    ]
    for index, pattern in enumerate(patterns):
        match = re.search(pattern, value)
        if not match:
            continue
        try:
            if index == 0:
                return dt.date(int(match.group(1)), int(match.group(2)), int(match.group(3)))
            if index == 1:
                return dt.date(int(match.group(3)), int(match.group(2)), int(match.group(1)))
            if index == 2:
                return dt.date(int(match.group(3)), MONTHS[match.group(2)[:3].lower()], int(match.group(1)))
            return dt.date(int(match.group(3)), MONTHS[match.group(1)[:3].lower()], int(match.group(2)))
        except Exception:
            return None
    return None


def find_dates_near(text: str, labels: list[str]) -> list[dt.date]:
    dates: list[dt.date] = []
    lower = text.lower()
    for label in labels:
        for match in re.finditer(re.escape(label), lower):
            window = text[match.start():match.start() + 260]
            found = parse_date(window)
            if found:
                dates.append(found)
    return dates


def extract_advt(text: str, title: str) -> str:
    haystack = f"{title}\n{text[:5000]}"
    patterns = [
        r"(?:Advertisement|Advt\.?|Notice)\s*(?:No\.?|Number)?\s*[:\-]?\s*([A-Z0-9][A-Z0-9/_\-() ]{2,48})",
        r"\b(CEN\s*\d{1,2}/\d{4})\b",
        r"\b(CRP[- ][A-Z/]+[- ][IVX]+)\b",
        r"\b(CRPD/[A-Z]+/\d{4}-\d{2}/\d+)\b",
        r"\b(R/[A-Za-z ,&]+/\d+/\d{4})\b",
    ]
    for pattern in patterns:
        match = re.search(pattern, haystack, re.I)
        if match:
            return clean_text(match.group(1)).strip(" .")
    return ""


def extract_posts(text: str) -> int:
    patterns = [
        r"(?:total\s+(?:number\s+of\s+)?(?:vacancies|posts)|number\s+of\s+(?:vacancies|posts)|vacancies|posts)\D{0,45}?(\d{1,6})",
        r"(\d{1,6})\s+(?:vacancies|posts)\b",
    ]
    for pattern in patterns:
        match = re.search(pattern, text, re.I)
        if match:
            value = int(match.group(1))
            if 0 < value <= 200000:
                return value
    return 0


def extract_fee(text: str) -> str:
    amounts = []
    for match in re.finditer(r"(?:₹|Rs\.?|INR)\s*([0-9]{2,5})", text, re.I):
        amount = int(match.group(1))
        if 10 <= amount <= 5000 and amount not in amounts:
            amounts.append(amount)
    if amounts:
        return " / ".join(f"₹{amount}" for amount in amounts[:4]) + " (category-wise; check official notice)"
    if re.search(r"\bno\s+(?:examination\s+)?fee\b|\bfee\s*[:\-]?\s*nil\b", text, re.I):
        return "No fee"
    return "Check official notice"


def extract_qualification(text: str) -> str:
    checks = [
        ("Post Graduate", r"post[\s-]?graduate|master'?s degree"),
        ("Graduate", r"\bgraduate\b|bachelor'?s degree"),
        ("12th + Diploma", r"higher secondary.*diploma|diploma.*higher secondary"),
        ("Madhyamik (10th)", r"madhyamik|secondary examination|class\s*x\b|10th"),
        ("B.V.Sc", r"b\.?\s*v\.?\s*sc"),
    ]
    for label, pattern in checks:
        if re.search(pattern, text, re.I):
            return label
    return "Check official notice"


def job_from_notice(source: dict, candidate: Candidate, pdf_text: str,
                    today: dt.date) -> tuple[dict | None, list[str]]:
    errors: list[str] = []
    last_dates = find_dates_near(pdf_text, [
        "last date", "closing date", "application closes",
        "last date for submission", "last date of receipt"])
    future_dates = sorted({d for d in last_dates if d >= today})
    if not future_dates:
        errors.append("no future last date extracted from official notice")
        return None, errors
    # Application closing is normally the earliest future closing-type date;
    # fee-payment/edit-window dates in the same notice can be later.
    last_date = future_dates[0]
    if (last_date - today).days > 366:
        errors.append("last date is more than one year away; manual review required")
        return None, errors
    start_dates = find_dates_near(pdf_text, [
        "starting date", "start date", "application begins", "online application starts",
        "submission of online application begins"])
    start_date = min([d for d in start_dates if d <= last_date], default=today)
    advt = extract_advt(pdf_text, candidate.title)
    title = clean_text(candidate.title)
    title = re.sub(r"^(detailed advertisement|advertisement|notice)\s*[:\-]?\s*", "", title, flags=re.I)
    if len(title) < 8:
        errors.append("title too short")
        return None, errors
    apply_url = source.get("applyUrl") or source["officialUrl"]
    host = urllib.parse.urlparse(apply_url).hostname or ""
    if host not in ALLOWED_APPLY_HOSTS:
        errors.append(f"apply host not allowlisted: {host}")
        return None, errors
    status = "upcoming" if start_date > today or candidate.classification == "upcoming" else "open"
    if candidate.classification == "update":
        status = "open"
    job = {
        "id": slugify(f"{source['id']}-{advt or title}-{last_date.year}"),
        "title": title[:220],
        "org": source["org"],
        "category": source["category"],
        "posts": extract_posts(pdf_text),
        "qualification": extract_qualification(pdf_text),
        "qualDetail": "Eligibility, age, fee and selection details are in the official notification. Please verify them before applying.",
        "advt": advt or "See official notification",
        "start": start_date.isoformat(),
        "lastDate": last_date.isoformat(),
        "fee": extract_fee(pdf_text),
        "applyUrl": apply_url,
        "officialUrl": candidate.url,
        "presetPhoto": source.get("presetPhoto", ""),
        "presetSig": source.get("presetSig", ""),
        "status": status,
        "source": source["id"],
        "sourceUrl": source["url"],
        "officialPdfUrl": candidate.url,
        "firstSeen": today.isoformat(),
        "lastVerified": today.isoformat(),
    }
    return job, errors


def dedupe_key(job: dict) -> str:
    advt = normalise_key(extract_advt(job.get("advt", ""), "") or job.get("advt", ""))
    aliases = {
        "STAFFSELECTIONCOMMISSIONSSC": "SSC", "STATEBANKOFINDIA": "SBI",
        "STATEBANKOFINDIASBI": "SBI", "RAILWAYRECRUITMENTBOARDSRRB": "RRBKOLKATA",
        "WESTBENGALPOLICE": "WBPRB", "KOLKATAPOLICE": "KOLKATAPOLICE",
        "WESTBENGALPOLICERECRUITMENTBOARD": "WBPRB",
        "WESTBENGALSCHOOLSERVICECOMMISSION": "WBSSC",
        "WESTBENGALBOARDOFPRIMARYEDUCATION": "WBBPE",
        "WESTBENGALHEALTHRECRUITMENTBOARD": "WBHRB",
    }
    raw_source = normalise_key(job.get("source") or job.get("org", ""))
    source = aliases.get(raw_source, raw_source)
    if advt and advt not in {"SEEOFFICIALNOTIFICATION", "CHECKOFFICIALNOTICE"}:
        return f"{source}:{advt}"
    return f"{source}:{normalise_key(job.get('title',''))}:{job.get('lastDate','')}"


def merge_jobs(existing: list[dict], discovered: list[dict], today: dt.date) -> list[dict]:
    merged: dict[str, dict] = {}
    for job in existing + discovered:
        last = parse_date(job.get("lastDate", ""))
        if not last or last < today:
            continue
        key = dedupe_key(job)
        if key not in merged:
            merged[key] = dict(job)
        else:
            # Discovered official data refreshes dates/status; curated detail wins
            # where it is richer than generic extracted text.
            old = merged[key]
            for field in ["lastDate", "status", "officialUrl", "officialPdfUrl", "lastVerified"]:
                if job.get(field):
                    old[field] = job[field]
            if job.get("posts") and not old.get("posts"):
                old["posts"] = job["posts"]
    return sorted(merged.values(), key=lambda j: (j.get("lastDate", ""), j.get("title", "")))


def validate_feed(feed: dict, today: dt.date) -> list[str]:
    errors: list[str] = []
    jobs = feed.get("jobs")
    if not isinstance(jobs, list) or not jobs:
        return ["feed has no jobs"]
    seen = set()
    for job in jobs:
        for field in ["id", "title", "org", "category", "lastDate", "applyUrl", "officialUrl"]:
            if not job.get(field):
                errors.append(f"{job.get('id','?')}: missing {field}")
        key = dedupe_key(job)
        if key in seen:
            errors.append(f"duplicate job key: {key}")
        seen.add(key)
        last = parse_date(job.get("lastDate", ""))
        if not last or last < today:
            errors.append(f"{job.get('id')}: expired or invalid lastDate")
        for field in ["applyUrl", "officialUrl"]:
            parsed = urllib.parse.urlparse(job.get(field, ""))
            if parsed.scheme != "https" or not parsed.hostname:
                errors.append(f"{job.get('id')}: invalid {field}")
    return errors


class Fetcher:
    def __init__(self, timeout: int = 25, delay: float = 1.0):
        self.timeout = timeout
        self.delay = delay
        self.robots: dict[str, urllib.robotparser.RobotFileParser | None] = {}

    def allowed(self, url: str) -> bool:
        parsed = urllib.parse.urlparse(url)
        origin = f"{parsed.scheme}://{parsed.netloc}"
        if origin not in self.robots:
            parser = urllib.robotparser.RobotFileParser()
            parser.set_url(origin + "/robots.txt")
            try:
                request = urllib.request.Request(
                    origin + "/robots.txt", headers={"User-Agent": USER_AGENT})
                with urllib.request.urlopen(request, timeout=min(self.timeout, 10)) as response:
                    lines = response.read(256 * 1024).decode("utf-8", "ignore").splitlines()
                parser.parse(lines)
                self.robots[origin] = parser
            except Exception:
                self.robots[origin] = None
        parser = self.robots[origin]
        return True if parser is None else parser.can_fetch(USER_AGENT, url)

    def fetch(self, url: str) -> tuple[bytes, str, int]:
        if not self.allowed(url):
            raise PermissionError(f"robots.txt disallows {url}")
        last_error: Exception | None = None
        for attempt in range(2):
            request = urllib.request.Request(url, headers={
                "User-Agent": USER_AGENT,
                "Accept": "text/html,application/json,application/pdf;q=0.9,*/*;q=0.5",
                "Accept-Language": "en-IN,en;q=0.9",
                "Connection": "close",
                "Referer": f"{urllib.parse.urlparse(url).scheme}://{urllib.parse.urlparse(url).netloc}/",
            })
            try:
                with urllib.request.urlopen(request, timeout=self.timeout) as response:
                    payload = response.read(12 * 1024 * 1024)
                    content_type = response.headers.get_content_type()
                    status = response.status
                break
            except Exception as exc:
                last_error = exc
                if attempt == 0:
                    time.sleep(1.5)
        else:
            raise last_error or RuntimeError("fetch failed")
        if self.delay:
            time.sleep(self.delay)
        return payload, content_type, status


def pdf_to_text(payload: bytes) -> str:
    if not payload.startswith(b"%PDF"):
        # Some official detail pages are HTML, not PDFs. Strip tags as notice text.
        text = payload.decode("utf-8", "ignore")
        text = re.sub(r"(?is)<script.*?</script>|<style.*?</style>", " ", text)
        return clean_text(re.sub(r"<[^>]+>", " ", text))
    with tempfile.TemporaryDirectory() as tmp:
        pdf = Path(tmp) / "notice.pdf"
        txt = Path(tmp) / "notice.txt"
        pdf.write_bytes(payload)
        result = subprocess.run(
            ["pdftotext", "-layout", str(pdf), str(txt)],
            capture_output=True, text=True, timeout=45)
        if result.returncode != 0 or not txt.exists():
            raise RuntimeError("pdftotext failed: " + result.stderr.strip()[:300])
        return txt.read_text("utf-8", "ignore")


def load_json(path: Path, default):
    try:
        return json.loads(path.read_text())
    except Exception:
        return default


def run(args) -> int:
    today = dt.datetime.now(IST).date()
    sources = load_json(ROOT / "sources.json", {"sources": []})["sources"]
    if args.source:
        sources = [s for s in sources if s["id"] in args.source]
    existing_feed = load_json(APP_ROOT / "data" / "jobs.json", {"jobs": []})
    existing = existing_feed.get("jobs", [])
    fetcher = Fetcher(timeout=args.timeout, delay=args.delay)
    deadline = time.monotonic() + args.deadline if args.deadline else None
    discovered: list[dict] = []
    report = {
        "date": today.isoformat(), "dryRun": not args.write,
        "sources": [], "review": [], "discovered": 0,
    }
    for source in sources:
        if deadline and time.monotonic() >= deadline:
            report["review"].append({"source": source["id"], "title": "source skipped",
                                      "url": source["url"], "errors": ["global deadline reached"]})
            continue
        source_report = {"id": source["id"], "url": source["url"], "candidates": 0,
                         "published": 0, "errors": []}
        if source.get("needsDiscovery") and not args.include_discovery:
            source_report["errors"].append("listing path needs live discovery; skipped safely")
            report["sources"].append(source_report)
            continue
        try:
            payload, content_type, status = fetcher.fetch(source["url"])
            source_report["httpStatus"] = status
            source_report["sha256"] = hashlib.sha256(payload).hexdigest()
            candidates = extract_candidates(source, payload, content_type)
            source_report["candidates"] = len(candidates)
            for candidate in candidates[:args.max_candidates]:
                if deadline and time.monotonic() >= deadline:
                    report["review"].append({
                        "source": source["id"], "title": candidate.title,
                        "url": candidate.url, "errors": ["global deadline reached"]})
                    break
                try:
                    notice_payload, notice_type, _ = fetcher.fetch(candidate.url)
                    notice_text = pdf_to_text(notice_payload)
                    job, errors = job_from_notice(source, candidate, notice_text, today)
                    if job:
                        discovered.append(job)
                        source_report["published"] += 1
                    else:
                        report["review"].append({
                            "source": source["id"], "title": candidate.title,
                            "url": candidate.url, "errors": errors})
                except Exception as exc:
                    report["review"].append({
                        "source": source["id"], "title": candidate.title,
                        "url": candidate.url, "errors": [str(exc)[:300]]})
        except Exception as exc:
            source_report["errors"].append(str(exc)[:300])
        report["sources"].append(source_report)

    merged = merge_jobs(existing, discovered, today)
    feed = {
        "version": 2,
        "updated": today.isoformat(),
        "note": "Real notifications only. Always verify on the official notice before applying.",
        "jobs": merged,
    }
    errors = validate_feed(feed, today)
    report["discovered"] = len(discovered)
    report["feedJobs"] = len(merged)
    report["validationErrors"] = errors
    report_path = ROOT / "state" / f"report-{today.isoformat()}.json"
    report_path.parent.mkdir(parents=True, exist_ok=True)
    report_path.write_text(json.dumps(report, indent=2, ensure_ascii=False))
    print(json.dumps(report, indent=2, ensure_ascii=False))
    if errors:
        return 2
    if args.write:
        for target in [APP_ROOT / "data" / "jobs.json",
                       APP_ROOT / "data-host" / "public" / "jobs.json"]:
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(json.dumps(feed, indent=2, ensure_ascii=False) + "\n")
        print("Wrote validated feed to data/jobs.json and data-host/public/jobs.json")
    else:
        print("Dry run only. Re-run with --write after reviewing the report.")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true", help="write validated feed files")
    parser.add_argument("--source", action="append", help="only this source id; repeatable")
    parser.add_argument("--max-candidates", type=int, default=12)
    parser.add_argument("--delay", type=float, default=1.0)
    parser.add_argument("--timeout", type=int, default=15, help="per-request timeout seconds")
    parser.add_argument("--deadline", type=int, default=900, help="global deadline seconds; 0 disables")
    parser.add_argument("--include-discovery", action="store_true",
                        help="also poll sources whose listing path is not yet verified")
    return run(parser.parse_args())


if __name__ == "__main__":
    sys.exit(main())
