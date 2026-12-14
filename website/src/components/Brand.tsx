import { useState } from "react";
import { Download, Menu, X } from "lucide-react";
export function Brand({ close }: { close?: () => void }) {
  const [failed, set] = useState(false);
  return (
    <a
      className="brand"
      onClick={close}
      href="#home"
      aria-label="FormMitra home"
    >
      {failed ? (
        "FormMitra"
      ) : (
        <img
          src="/logo.png"
          width="184"
          height="54"
          alt="FormMitra"
          onError={() => set(true)}
        />
      )}
    </a>
  );
}
export function Apk() {
  return (
    <a
      className="btn primary"
      href="/download/FormMitra-v2.4.apk"
      download
      aria-label="Download FormMitra Android app version 2.4 APK"
    >
      <Download />
      Download APK · v2.4
    </a>
  );
}
export const links = ["Features", "How It Works", "FAQ"];
export function link(label: string, close?: () => void) {
  return (
    <a
      key={label}
      onClick={close}
      href={"#" + label.toLowerCase().replaceAll(" ", "-")}
    >
      {label}
    </a>
  );
}
export function Header() {
  const [open, set] = useState(false);
  return (
    <header
      onKeyDown={(e) => {
        if (e.key === "Escape") {
          set(false);
          document.getElementById("toggle")?.focus();
        }
      }}
      onBlur={(e) => {
        if (!e.currentTarget.contains(e.relatedTarget)) set(false);
      }}
    >
      <div className="wrap flex items-center justify-between">
        <Brand close={() => set(false)} />
        <button
          className="md:hidden p-2"
          id="toggle"
          aria-label="Toggle navigation"
          aria-controls="navigation"
          aria-expanded={open}
          onClick={() => set(!open)}
        >
          {open ? <X /> : <Menu />}
        </button>
        <nav
          id="navigation"
          className={(open ? "flex" : "hidden") + " md:flex"}
        >
          {links.map((label) => link(label, () => set(false)))}
          <a href="/docs.html" onClick={() => set(false)}>
            Docs
          </a>
          <a
            href="https://github.com/eliot-99/FormMitra"
            target="_blank"
            rel="noopener noreferrer"
            onClick={() => set(false)}
          >
            GitHub
          </a>
          <div className="md:hidden">
            <Apk />
          </div>
        </nav>
        <div className="hidden md:block">
          <Apk />
        </div>
      </div>
    </header>
  );
}
