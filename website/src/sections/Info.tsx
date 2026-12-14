import {
  SlidersHorizontal,
  ScanFace,
  PenTool,
  Layers,
  ShieldCheck,
  Share2,
  Plus,
  Minus,
  WifiOff,
  IndianRupee,
  BookOpen,
} from "lucide-react";
import { Brand, link } from "../components/Brand";
import { useState } from "react";
const features = [
  [
    SlidersHorizontal,
    "Exact KB Engine",
    "Set the minimum and maximum file size. FormMitra adjusts JPEG quality to fit the range.",
  ],
  [
    ScanFace,
    "Smart Crop",
    "Line up your face with the guide and leave enough space above your head.",
  ],
  [
    PenTool,
    "Signature Cleanup",
    "Turn grey paper white and darken faint ink so every stroke stays visible.",
  ],
  [
    Layers,
    "30+ Exam Presets",
    "SSC, WBPSC, WBSSC, Primary TET, WB/Kolkata Police, WBHRB, bank, railway and more—adjust every number to your notice.",
  ],
  [
    ShieldCheck,
    "On-Device & Private",
    "Photos and signatures are processed on your phone and never uploaded. Internet is used only for official job notices and links.",
  ],
  [
    Share2,
    "One-Tap Save & Share",
    "Save the finished files to your phone or share them directly with another device.",
  ],
] as const;
const steps = [
  [
    "Choose your exam",
    "Pick a preset and compare it with your application notice.",
  ],
  [
    "Crop photo & signature",
    "Frame your face and leave a clear margin around your signature.",
  ],
  [
    "Download portal-ready file",
    "Check the preview, then save your JPEG for the application.",
  ],
];
const questions = [
  [
    ScanFace,
    "Photo upload",
    "Photo rejected hole ki korbo?",
    "Compare the file type, pixel dimensions and KB range with your notice. Check the background and face position. If live capture is required, take a new photo on the portal.",
  ],
  [
    PenTool,
    "Signature size",
    "What size should my signature be?",
    "It depends on the form. A common banking format is 140 × 60 px at 10–20 KB. Check the notice before saving.",
  ],
  [
    WifiOff,
    "Offline access",
    "Offline kaj kore?",
    "Photo and signature cropping/compression works without internet. The Sarkari Jobs feed and official apply links need internet.",
  ],
  [
    Layers,
    "Exam presets",
    "Which exams does FormMitra support?",
    "Presets include SSC, WBPSC, WBSSC SLST combined photo + signature, WBBPE Primary TET, WB Police, Kolkata Police, WBHRB, WBSEDCL, ICDS Paschim Bardhaman, IBPS, SBI, UPSC, RRB and NTA. Every value is editable if a notice changes.",
  ],
  [
    ShieldCheck,
    "Privacy",
    "Are my photos and signatures safe?",
    "FormMitra processes photos and signatures on your phone. Your images never leave your device unless you choose to share them.",
  ],
  [
    IndianRupee,
    "Pricing",
    "Is FormMitra free?",
    "Yes. The Android app is free to download and use.",
  ],
] as const;
export function Info() {
  const [active, set] = useState(0);
  const [Topic, label] = questions[active] ?? [BookOpen, "All topics"];
  return (
    <>
      <section className="wrap blockspace" id="features">
        <h2>Inside FormMitra</h2>
        <div className="cards">
          {features.map(([Icon, title, body]) => (
            <article key={title}>
              <Icon />
              <h3>{title}</h3>
              <p>{body}</p>
            </article>
          ))}
        </div>
      </section>
      <section className="wrap blockspace" id="how-it-works">
        <h2>How it works</h2>
        <div className="cards steps">
          {steps.map(([title, body], i) => (
            <article key={title}>
              <div className="number">
                <i />
                <i />
                <i />
                <i />0{i + 1}
              </div>
              <h3>{title}</h3>
              <p>{body}</p>
            </article>
          ))}
        </div>
      </section>
      <section className="privacy" id="privacy">
        <div className="wrap blockspace">
          <ShieldCheck size={48} />
          <h2>Your photos stay on your phone.</h2>
          <p>
            No account. No photo uploads. Crop and compress on your phone;
            internet is only for official job notices and links.
          </p>
        </div>
      </section>
      <section className="wrap blockspace faq" id="faq">
        <div className="faq-intro">
          <h2>
            Frequently asked <span>questions</span>
          </h2>
          <div className="topic-stack" aria-hidden="true">
            <div className="topic-sheet">
              <div className="topic-icon" key={label}>
                <Topic strokeWidth={1.6} />
              </div>
              <div>
                {label}
                <span>
                  {active < 0 ? "—" : String(active + 1).padStart(2, "0")} /{" "}
                  {String(questions.length).padStart(2, "0")}
                </span>
              </div>
            </div>
          </div>
        </div>
        <div className="questions">
          {questions.map(([, , q, a], i) => (
            <div
              key={q}
              className={active === i ? "question open" : "question"}
            >
              <h3>
                <button
                  aria-expanded={active === i}
                  aria-controls={"answer" + i}
                  onClick={() => set(active === i ? -1 : i)}
                >
                  <span aria-hidden="true">
                    {String(i + 1).padStart(2, "0")}
                  </span>
                  {q}
                  {active === i ? <Minus /> : <Plus />}
                </button>
              </h3>
              <div
                className="answer"
                id={"answer" + i}
                aria-hidden={active !== i}
              >
                <div>
                  <p>{a}</p>
                </div>
              </div>
            </div>
          ))}
        </div>
      </section>
    </>
  );
}
export function Footer() {
  return (
    <footer>
      <div className="wrap">
        <div className="flex flex-wrap justify-between gap-6">
          <div>
            <Brand />
            <p>Photo and signature tools for Indian forms.</p>
          </div>
          <nav aria-label="Footer">
            {["Features", "How It Works", "FAQ", "Privacy"].map((label) =>
              link(label),
            )}
          </nav>
        </div>
        <div className="flex flex-wrap justify-between gap-3 border-t border-gray-300 pt-6 mt-8">
          <span>© {new Date().getFullYear()} FormMitra · Android v2.3</span>
          <a href="/docs.html">Docs</a>
          <a
            href="https://github.com/eliot-99/FormMitra"
            target="_blank"
            rel="noopener noreferrer"
          >
            GitHub
          </a>
          <span>Developer: Saptarshi Ghosh</span>
          <span>Made in India</span>
        </div>
      </div>
    </footer>
  );
}
