import EnterprisePortal from "./pages/EnterprisePortal";
import PlatformLanding from "./pages/PlatformLanding";
import KycOnboarding from "./pages/KycOnboarding";
import CancelHold from "./pages/CancelHold";
import { Suspense, lazy, useEffect, useState } from "react";

import Login from "./pages/Login";
import { Privacy, Terms } from "./pages/Legal";
import NotFound from "./pages/NotFound";
import CookieBanner from "./components/CookieBanner";
import MobileChrome from "./components/MobileChrome";
import SmartBot from "./components/SmartBot";
import ThemeToggle from "./components/ThemeToggle";
import { NavigationContext } from "./lib/navigation";
import "./styles/smartbot.css";
import { usePath, KNOWN_PATHS } from "./lib/router";
import { useDocumentMeta } from "./lib/seo";
import { loadAnalytics } from "./lib/analytics";
import { prefetch, clearApiCache } from "./lib/api";

const API_URL = import.meta.env.VITE_API_URL || "http://localhost:8081";
const Dashboard = lazy(() => import("./pages/Dashboard"));
const OfficerDashboard = lazy(() => import("./pages/OfficerDashboard"));
const Transfer = lazy(() => import("./pages/Transfer"));
const Beneficiaries = lazy(() => import("./pages/Beneficiaries"));
const Transactions = lazy(() => import("./pages/Transactions"));
const Profile = lazy(() => import("./pages/Profile"));
const Security = lazy(() => import("./pages/Security"));
const SafetyCenter = lazy(() => import("./pages/SafetyCenter"));

// Keep the original stylesheet order (pages are lazy-loaded, so import their CSS here):
import "./styles/dashboard.css";
import "./styles/transactions.css";
import "./styles/transfer.css";
import "./styles/beneficiaries.css";
import "./styles/theme.css";
import "./styles/ui.css";
import "./styles/responsive.css";
import "./styles/layout.css";
import "./styles/profile-editor.css";
import "./styles/cases.css";
import "./styles/safety.css";
import "./styles/adaptive.css";
import "./styles/kyc.css";
import "./styles/illustrations.css";
import "./styles/design.css";
import "./styles/visual-details.css";

function Loading() {
  return (
    <div role="status" aria-live="polite" style={{ minHeight: "100vh", display: "grid", placeItems: "center", color: "#3f5359", fontWeight: 600 }}>
      Loading SmartBank...
    </div>
  );
}

function App() {
  const [path, navigate] = usePath();
  useEffect(() => { if(path !== "/cancel-hold") loadAnalytics(); }, [path]);

  const [token, setToken] = useState(
    localStorage.getItem("smartbank_token")
  );

  const [role, setRole] = useState(
    localStorage.getItem("smartbank_role")
  );

  const [enterpriseSession,setEnterpriseSession]=useState(null);
  useEffect(()=>{
    if(!token||role==="CUSTOMER")return;
    const controller=new AbortController();
    fetch(API_URL+"/api/enterprise/session",{headers:{Authorization:"Bearer "+token},signal:controller.signal})
      .then(async r=>{if(!r.ok)throw new Error("Workspace access unavailable. Sign in again.");return r.json();})
      .then(data=>setEnterpriseSession({token,data})).catch(e=>{if(e.name!=="AbortError")setEnterpriseSession({token,error:e.message});});
    return ()=>controller.abort();
  },[token,role]);
  const [activePage, setActivePage] = useState("dashboard");
  const [menuOpen, setMenuOpen] = useState(false);
  const [kycGate, setKycGate] = useState(null);
  const [kycRetry, setKycRetry] = useState(0);
  const verified = role === "BANK_OFFICER" || (kycGate?.token === token && kycGate?.status?.kycStatus === "VERIFIED" && kycGate?.status?.customerStatus === "ACTIVE");

  useEffect(() => {
    if (!token || role !== "CUSTOMER") return;
    const controller = new AbortController();
    fetch(`${API_URL}/api/kyc/status`, {headers:{Authorization:`Bearer ${token}`},cache:"no-store",signal:controller.signal})
      .then(async r => {
        if (!r.ok) throw new Error(r.status === 401 || r.status === 403 ? "Session expired. Please sign in again." : "Unable to check verification status.");
        return r.json();
      }).then(status => setKycGate({token,status})).catch(error => {
        if(error.name !== "AbortError") setKycGate({token,error:error.message});
      });
    return () => controller.abort();
  }, [token,role,kycRetry]);

  // Warm data + page chunks as soon as a customer session exists.
  useEffect(() => {
    if (!token || role !== "CUSTOMER" || !verified) return;
    prefetch(API_URL, token);
    const idle = window.requestIdleCallback || ((fn) => setTimeout(fn, 800));
    idle(() => {
      import("./pages/Transfer");
      import("./pages/Beneficiaries");
      import("./pages/Transactions");
      import("./pages/SafetyCenter");
    });
  }, [token, role, verified]);
  useDocumentMeta(
    path !== "/" ? null : token ? "Dashboard" : "Sign in",
    token ? "Your SmartBank dashboard." : "Sign in or open a SmartBank account: secure digital banking with risk-aware transfers."
  );

  const handleLogin = (loginToken, loginRole) => {
    setKycGate(null);
    localStorage.setItem("smartbank_token", loginToken);
    localStorage.setItem("smartbank_role", loginRole);

    setToken(loginToken);
    setRole(loginRole);
    setActivePage("dashboard");
  };

  const handleLogout = () => {
    clearApiCache();
    localStorage.removeItem("smartbank_token");
    localStorage.removeItem("smartbank_role");

    setMenuOpen(false);
    setKycGate(null);
    setToken(null);
    setRole(null);
    setActivePage("dashboard");
  };

  const handleNavigate = (page) => {
    setActivePage(page);
    setMenuOpen(false);
    window.scrollTo({ top: 0, behavior: "instant" });
  };

  // =========================================
  // LOGIN
  // =========================================

  const signedIn = Boolean(token && path === "/" && verified);
  const withChrome = (view) => (
    <NavigationContext.Provider value={{ open: menuOpen, setOpen: setMenuOpen }}>
      <div className={signedIn ? "app-shell signed-in-shell" : "app-shell public-shell"}>
        {!signedIn && <div className="public-tools"><ThemeToggle/></div>}
        <CookieBanner onNavigate={navigate} signedIn={signedIn} />
        {view}
        {signedIn && <MobileChrome role={role} activePage={activePage} onNavigate={handleNavigate} />}
        {signedIn && role !== "BANK_OFFICER" && <SmartBot token={token} onLogout={handleLogout} />}
      </div>
    </NavigationContext.Provider>
  );

  // Public pages (available signed in or out)
  if (path === "/cancel-hold") return <div className="app-shell public-shell"><div className="public-tools"><ThemeToggle/></div><CancelHold onNavigate={navigate}/></div>;
  if (path === "/platform") return withChrome(<PlatformLanding onNavigate={navigate}/>);
  if (path === "/privacy") return withChrome(<Privacy onNavigate={navigate} />);
  if (path === "/terms") return withChrome(<Terms onNavigate={navigate} />);
  if (!KNOWN_PATHS.includes(path)) return withChrome(<NotFound onNavigate={navigate} />);

  if (!token) {
    return withChrome(<Login onLogin={handleLogin} onNavigate={navigate} />);
  }

  if (role !== "CUSTOMER") {
    if(enterpriseSession?.token!==token)return withChrome(<Loading/>);
    if(enterpriseSession.error)return withChrome(<main className="kyc-shell"><section className="kyc-card"><h1>Workspace unavailable</h1><p role="alert">{enterpriseSession.error}</p><button onClick={handleLogout}>Sign out</button></section></main>);
    const session=enterpriseSession.data;
    if(path==="/enterprise"||role!=="BANK_OFFICER")
      return <EnterprisePortal token={token} session={session} onLogout={handleLogout} onLegacy={role==="BANK_OFFICER"?()=>navigate("/"):undefined}/>;
  }
  if (role !== "BANK_OFFICER" && !verified) {
    if (kycGate?.token !== token) return withChrome(<Loading />);
    if (kycGate.error) return withChrome(<section className="kyc-shell"><div className="kyc-card"><h1>Verification status unavailable</h1><p role="alert">{kycGate.error}</p><button className="primary-action-button" onClick={() => {setKycGate(null);setKycRetry(n=>n+1);}}>Try again</button><button className="back-dashboard-button" onClick={handleLogout}>Sign out</button></div></section>);
    return withChrome(<KycOnboarding token={token} status={kycGate.status} onStatus={status => {clearApiCache();setKycGate({token,status});}} onLogout={handleLogout} />);
  }

  // =========================================
  // BANK OFFICER
  // =========================================

  if (role === "BANK_OFFICER") {
    return withChrome(
      <Suspense fallback={<Loading />}>
      <OfficerDashboard
        token={token}
        onLogout={handleLogout}
        onNavigate={handleNavigate}
        onEnterprise={()=>navigate("/enterprise")}
      />
      </Suspense>
    );
  }

  // =========================================
  // CUSTOMER DASHBOARD
  // =========================================

  if (activePage === "dashboard") {
    return withChrome(
      <Suspense fallback={<Loading />}>
      <Dashboard
        token={token}
        onLogout={handleLogout}
        onNavigate={handleNavigate}
      />
      </Suspense>
    );
  }

  if (activePage === "transfer") {
    return withChrome(
      <Suspense fallback={<Loading />}>
      <Transfer
        token={token}
        onLogout={handleLogout}
        onNavigate={handleNavigate}
      />
      </Suspense>
    );
  }

  if (activePage === "beneficiaries") {
    return withChrome(
      <Suspense fallback={<Loading />}>
      <Beneficiaries
        token={token}
        onLogout={handleLogout}
        onNavigate={handleNavigate}
      />
      </Suspense>
    );
  }

  if (activePage === "transactions") {
    return withChrome(
      <Suspense fallback={<Loading />}>
      <Transactions
        token={token}
        onLogout={handleLogout}
        onNavigate={handleNavigate}
      />
      </Suspense>
    );
  }

  if (activePage === "profile") {
    return withChrome(
      <Suspense fallback={<Loading />}>
      <Profile
        token={token}
        onLogout={handleLogout}
        onNavigate={handleNavigate}
      />
      </Suspense>
    );
  }

  if (activePage === "security") {
    return withChrome(
      <Suspense fallback={<Loading />}>
      <Security
        token={token}
        onLogout={handleLogout}
        onNavigate={handleNavigate}
      />
      </Suspense>
    );
  }

  if (activePage === "safety") {
    return withChrome(
      <Suspense fallback={<Loading />}>
      <SafetyCenter
        token={token}
        onLogout={handleLogout}
        onNavigate={handleNavigate}
      />
      </Suspense>
    );
  }

  return null;
}

export default App;