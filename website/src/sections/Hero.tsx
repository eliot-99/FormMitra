import {
  ArrowDownRight,
  BatteryFull,
  Check,
  ChevronDown,
  CircleCheck,
  FileCheck2,
  Layers,
  LockKeyhole,
  Maximize,
  PenLine,
  ScanLine,
  Signal,
  Wifi,
  WifiOff,
} from "lucide-react";
import { Apk } from "../components/Brand";
function Phone() {
  return (
    <div
      className="stage"
      role="img"
      aria-label="Example FormMitra screen with a cropped portrait at 200 by 230 pixels, 32 KB, and a handwritten signature."
    >
      <div className="drawing" aria-hidden="true">
        <div className="ruler" />
        <div className="ruler vertical" />
        <div className="guides">
          <b />
          <b />
          <b />
          <b />
        </div>
        <div className="phone">
          <div className="screen">
            <div className="status flex items-center">
              9:41 <Signal className="ml-auto" />
              <Wifi />
              <BatteryFull />
            </div>
            <img className="appname" src="/logo.png" alt="" />
            <div className="preset flex items-center">
              <Layers />
              SSC <ChevronDown className="ml-auto" />
            </div>
            <div className="measure">
              <span>200 px</span>
            </div>
            <div className="photo">
              <img src="/sample.webp" alt="" />
              <i />
              <i />
              <i />
              <i />
              <div className="measure side">
                <span>230 px</span>
              </div>
            </div>
            <div className="ready">
              <strong>32 KB</strong>
              <CircleCheck />
              Portal Ready
            </div>
            <div className="sign">
              <div className="flex items-center gap-2">
                <PenLine />
                Signature
              </div>
              <svg
                viewBox="0 0 190 52"
                fill="none"
                stroke="currentColor"
                strokeWidth="2"
                strokeLinecap="round"
                strokeLinejoin="round"
              >
                <path d="M8 43Q37 5 44 6Q49 5 29 45M10 32L56 23M46 39Q72 -4 67 11T48 39Q68 20 64 31T74 29Q69 42 81 32T88 32Q83 43 97 29M79 21l2 -2M100 38Q157 -9 139 10Q95 61 126 30Q152 11 128 34Q122 43 144 27Q135 41 151 31T159 32Q159 36 181 22M64 48Q112 36 170 37" />
              </svg>
            </div>
          </div>
        </div>
        <div className="chip pixels">
          <Maximize />
          200 × 230 px
        </div>
        <div className="chip dpi">
          <ScanLine />
          300 DPI
        </div>
        <div className="chip kb">
          <PenLine />
          10–20 KB
        </div>
      </div>
    </div>
  );
}
const exams = [
  "SSC",
  "WBPSC",
  "WBSSC SLST",
  "Primary TET",
  "WB Police",
  "Kolkata Police",
  "WBHRB",
  "IBPS",
  "SBI",
  "UPSC",
  "RRB",
  "NTA",
  "NEET",
  "JEE",
  "Passport",
  "PAN",
];
export function Hero() {
  return (
    <>
      <section className="wrap hero">
        <div className="intro">
          <div className="badge">
            <WifiOff />
            Photo offline <span>·</span> No upload <span>·</span> Free
          </div>
          <h1>
            Form er photo,
            <br />
            exact KB te.
            <br />
            <span>
              Ekbare.
              <svg
                viewBox="0 0 300 16"
                preserveAspectRatio="none"
                aria-hidden="true"
              >
                <path d="M2 14Q126 -7 297 10Q145 5 2 16" fill="currentColor" />
              </svg>
            </span>
          </h1>
          <p>
            Resize photos and signatures to the exact KB, pixels and DPI your
            exam form needs. Right on your Android phone.
          </p>
          <div className="flex gap-3 flex-wrap">
            <Apk />
            <a className="btn secondary" href="#how-it-works">
              How It Works <ArrowDownRight />
            </a>
          </div>
          <div className="stats">
            <span>
              <Layers />
              30+ exam presets
            </span>
            <span>
              <FileCheck2 />
              Exact KB
            </span>
            <span>
              <LockKeyhole />0 uploads
            </span>
          </div>
        </div>
        <Phone />
      </section>
      <div className="ticker" aria-hidden="true">
        <div>
          {[0, 1, 2].map((n) => (
            <div key={n}>
              {exams.map((x) => (
                <span key={x}>
                  <Check />
                  {x}
                </span>
              ))}
            </div>
          ))}
        </div>
      </div>
    </>
  );
}
