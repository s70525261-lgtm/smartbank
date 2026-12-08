import { useEffect, useState } from "react";

// Tiny History-API router: no dependency, works with the app's existing page state.
export function usePath() {
  const [path, setPath] = useState(window.location.pathname);
  useEffect(() => {
    const onPop = () => setPath(window.location.pathname);
    window.addEventListener("popstate", onPop);
    return () => window.removeEventListener("popstate", onPop);
  }, []);
  return [path.replace(/\/+$/, "") || "/", (to) => {
    window.history.pushState({}, "", to);
    window.scrollTo(0, 0);
    setPath(to);
  }];
}

export const KNOWN_PATHS = ["/", "/privacy", "/terms", "/cancel-hold", "/platform", "/enterprise"];
