import { createRoot } from "react-dom/client";
import { useEffect } from "react";
import "@fontsource-variable/inter/index.css";
import "@fontsource-variable/sora/index.css";
import "./style.css";
import { Header } from "./components/Brand";
import { Hero } from "./sections/Hero";
import { Info, Footer } from "./sections/Info";
function App() {
  useEffect(() => {
    if (!("IntersectionObserver" in window)) return;
    const observer = new IntersectionObserver((entries) =>
      entries.forEach((entry) => {
        if (entry.isIntersecting) {
          entry.target.classList.add("reveal");
          observer.unobserve(entry.target);
        }
      }),
    );
    document
      .querySelectorAll(".blockspace")
      .forEach((node) => observer.observe(node));
    return () => observer.disconnect();
  }, []);
  return (
    <>
      <Header />
      <main id="home">
        <Hero />
        <Info />
      </main>
      <Footer />
    </>
  );
}
createRoot(document.getElementById("root")!).render(<App />);
