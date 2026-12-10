import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Outlet, useLocation } from "react-router-dom";
import {
  fetchMe,
  fetchMessages,
  fetchUserInfo,
  type Me,
  type UserInfo,
} from "../api/client";
import { SessionContext, type Session } from "../session/SessionContext";
import SidePanel from "./SidePanel";
import "./layout.css";
import "./print.css";

// Matches the `max-width: 899px` breakpoint in layout.css.
const DESKTOP_QUERY = "(min-width: 900px)";

type State =
  | { status: "loading" }
  | { status: "error"; message: string }
  | { status: "ready"; info: UserInfo };

const LOGGED_OUT: Me = { loggedIn: false, loginEnabled: false };

// A failed /auth/me is non-fatal: treat the visitor as logged out.
const safeMe = () => fetchMe().catch(() => LOGGED_OUT);

export default function Shell() {
  const [state, setState] = useState<State>({ status: "loading" });
  const [me, setMe] = useState<Me>(LOGGED_OUT);
  const [unread, setUnread] = useState(0);
  const [attempt, setAttempt] = useState(0);
  const [drawerOpen, setDrawerOpen] = useState(false);
  const location = useLocation();
  const burgerRef = useRef<HTMLButtonElement>(null);
  const wasOpen = useRef(false);

  useEffect(() => {
    let cancelled = false;
    setState({ status: "loading" });
    Promise.all([fetchUserInfo(), safeMe()]).then(
      ([info, me]) => {
        if (cancelled) return;
        setMe(me);
        setState({ status: "ready", info });
      },
      (err: unknown) =>
        !cancelled &&
        setState({
          status: "error",
          message: err instanceof Error ? err.message : "Request failed",
        }),
    );
    return () => {
      cancelled = true;
    };
  }, [attempt]);

  const loggedIn = state.status === "ready" && me.loggedIn;
  const refreshUnread = useCallback(async () => {
    if (!loggedIn) return;
    try {
      setUnread((await fetchMessages()).unread);
    } catch {
      // the badge is a convenience; keep the last known count
    }
  }, [loggedIn]);

  useEffect(() => {
    if (loggedIn) void refreshUnread();
    else setUnread(0);
  }, [loggedIn, refreshUnread]);

  const refreshInfo = useCallback(async () => {
    try {
      const info = await fetchUserInfo();
      setState((s) => (s.status === "ready" ? { status: "ready", info } : s));
    } catch {
      // keep showing the current content
    }
  }, []);
  const refreshMe = useCallback(async () => setMe(await safeMe()), []);

  const session = useMemo<Session>(
    () => ({ me, unread, refreshInfo, refreshMe, refreshUnread }),
    [me, unread, refreshInfo, refreshMe, refreshUnread],
  );

  // Close the drawer whenever the route changes.
  useEffect(() => {
    setDrawerOpen(false);
  }, [location.pathname]);

  useEffect(() => {
    if (!drawerOpen) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setDrawerOpen(false);
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [drawerOpen]);

  // Widening to desktop hides the hamburger and drawer; close without stealing focus,
  // otherwise .content would stay inert on a viewport where the drawer is not shown.
  useEffect(() => {
    let mq: MediaQueryList | undefined;
    try {
      mq = window.matchMedia?.(DESKTOP_QUERY);
    } catch {
      mq = undefined;
    }
    if (!mq) return;
    const onChange = (e: { matches: boolean }) => {
      if (e.matches) {
        wasOpen.current = false;
        setDrawerOpen(false);
      }
    };
    mq.addEventListener("change", onChange);
    return () => mq.removeEventListener("change", onChange);
  }, []);

  // Focus management: into the drawer on open, back to the hamburger on close
  // (the closed panel is visibility:hidden, which would otherwise drop focus to body).
  useEffect(() => {
    if (drawerOpen) {
      document
        .querySelector<HTMLElement>("#side-panel nav a, #side-panel nav button")
        ?.focus();
    } else if (wasOpen.current) {
      burgerRef.current?.focus();
    }
    wasOpen.current = drawerOpen;
  }, [drawerOpen]);

  const retry = useCallback(() => setAttempt((n) => n + 1), []);

  if (state.status === "loading") {
    return (
      <main className="shell-status" role="status">
        Loading…
      </main>
    );
  }
  if (state.status === "error") {
    return (
      <main className="shell-status" role="alert">
        <p>Could not load the site: {state.message}</p>
        <button type="button" onClick={retry}>
          Retry
        </button>
      </main>
    );
  }

  return (
    <SessionContext.Provider value={session}>
      <div className="shell">
        <header className="topbar">
          <button
            ref={burgerRef}
            type="button"
            className="hamburger"
            aria-label="Menu"
            aria-expanded={drawerOpen}
            aria-controls="side-panel"
            onClick={() => setDrawerOpen((o) => !o)}
          >
            <span aria-hidden="true">☰</span>
          </button>
          <span className="topbar-name">{state.info.name}</span>
        </header>
        <SidePanel info={state.info} open={drawerOpen} />
        {drawerOpen && (
          <div
            className="scrim"
            onClick={() => setDrawerOpen(false)}
            aria-hidden="true"
          />
        )}
        {/* inert keeps the content out of the tab order and a11y tree while the drawer is open */}
        <div className="content" {...(drawerOpen ? { inert: "" } : {})}>
          <Outlet context={state.info} />
        </div>
      </div>
    </SessionContext.Provider>
  );
}
