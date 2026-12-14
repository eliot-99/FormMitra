import datetime as dt
import json
import re
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import scrape_jobs as scraper

TODAY = dt.date(2026, 12, 15)
SOURCE = {
    "id": "wbpsc", "org": "WBPSC", "category": "West Bengal",
    "url": "https://psc.wb.gov.in/whats_new.jsp",
    "officialUrl": "https://psc.wb.gov.in",
    "applyUrl": "https://psc.wb.gov.in",
    "presetPhoto": "wbpsc-photo", "presetSig": "wbpsc-sig",
    "include": ["detailed advertisement", "advertisement no"],
    "exclude": ["result", "answer key"],
}


class ScraperTest(unittest.TestCase):
    def test_extracts_only_job_candidates(self):
        html = b"""
        <table>
          <tr><td>DETAILED ADVERTISEMENT FOR CLERK (ADVT. NO. 01/2026)</td>
              <td><a href="/Download?param1=clerk.pdf">Download</a></td></tr>
          <tr><td>RESULT OF WBCS</td><td><a href="/result.pdf">Download</a></td></tr>
        </table>"""
        candidates = scraper.extract_candidates(SOURCE, html, "text/html")
        self.assertEqual(1, len(candidates))
        self.assertIn("CLERK", candidates[0].title)
        self.assertTrue(candidates[0].url.startswith("https://psc.wb.gov.in/Download"))

    def test_sbi_style_download_link_uses_latest_entry(self):
        source = dict(SOURCE, id="sbi", include=["advertisement no", "online registration"],
                      exclude=["interview schedule", "provisionally selected"])
        html = b"""
        <div>OLD POST (INTERVIEW SCHEDULE ANNOUNCED) ADVERTISEMENT NO: CRPD/SCO/2026-27/26</div>
        <div>RECRUITMENT OF MANAGER (SECURITY) (Online Registration Extended till 20.12.2026)
        ADVERTISEMENT NO: CRPD/SCO/2026-27/28
        DOWNLOAD ADVERTISEMENT <a href="/notice.pdf">English</a></div>"""
        candidates = scraper.extract_candidates(source, html, "text/html")
        self.assertEqual(1, len(candidates))
        self.assertIn("MANAGER (SECURITY)", candidates[0].title)

    def test_notice_requires_future_last_date(self):
        candidate = scraper.Candidate(
            "wbpsc", "Detailed Advertisement for Clerk", "https://psc.wb.gov.in/clerk.pdf")
        job, errors = scraper.job_from_notice(
            SOURCE, candidate, "Advertisement No. 01/2026. Total vacancies 120.", TODAY)
        self.assertIsNone(job)
        self.assertTrue(errors)

    def test_notice_extracts_real_fields(self):
        candidate = scraper.Candidate(
            "wbpsc", "Detailed Advertisement for Clerk", "https://psc.wb.gov.in/clerk.pdf")
        text = """
        Advertisement No. 01/2026
        Online application starts 16 December 2026.
        Last date for submission of online application is 30 December 2026.
        Total number of vacancies 120. Graduate candidates may apply.
        Application fee Rs. 210. No fee for SC/ST candidates.
        """
        job, errors = scraper.job_from_notice(SOURCE, candidate, text, TODAY)
        self.assertEqual([], errors)
        self.assertEqual("2026-12-30", job["lastDate"])
        self.assertEqual(120, job["posts"])
        self.assertEqual("Graduate", job["qualification"])
        self.assertIn("210", job["fee"])

    def test_merge_dedupes_and_expires(self):
        old = {
            "id": "old", "title": "Clerk", "org": "WBPSC", "category": "West Bengal",
            "advt": "01/2026", "source": "wbpsc", "lastDate": "2026-12-30",
            "applyUrl": "https://psc.wb.gov.in", "officialUrl": "https://psc.wb.gov.in",
            "posts": 120, "status": "open",
        }
        duplicate = dict(old, id="duplicate", officialUrl="https://psc.wb.gov.in/new.pdf")
        expired = dict(old, id="expired", advt="02/2026", lastDate="2026-12-14")
        merged = scraper.merge_jobs([old, expired], [duplicate], TODAY)
        self.assertEqual(1, len(merged))
        self.assertEqual("https://psc.wb.gov.in/new.pdf", merged[0]["officialUrl"])

    def test_source_preset_ids_exist_in_app(self):
        app = Path(__file__).resolve().parents[2]
        presets = set(re.findall(r'Preset\("([^"]+)"',
                                 (app / "src/com/formmitra/app/Presets.kt").read_text()))
        sources = json.loads((app / "jobs-scraper/sources.json").read_text())["sources"]
        self.assertEqual(31, len(presets))
        for source in sources:
            for key in ("presetPhoto", "presetSig"):
                if source[key]:
                    self.assertIn(source[key], presets, f"{source['id']} {key}")
        wbssc = next(source for source in sources if source["id"] == "wbssc")
        self.assertEqual("wbssc-combined", wbssc["presetPhoto"])
        self.assertEqual("", wbssc["presetSig"])

    def test_validation_rejects_expired_and_duplicate(self):
        job = {
            "id": "x", "title": "Clerk", "org": "WBPSC", "category": "West Bengal",
            "advt": "01/2026", "source": "wbpsc", "lastDate": "2026-12-14",
            "applyUrl": "https://psc.wb.gov.in", "officialUrl": "https://psc.wb.gov.in",
        }
        errors = scraper.validate_feed({"jobs": [job, dict(job)]}, TODAY)
        self.assertTrue(any("expired" in e for e in errors))
        self.assertTrue(any("duplicate" in e for e in errors))


if __name__ == "__main__":
    unittest.main()
