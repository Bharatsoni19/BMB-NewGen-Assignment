window.BMB_AUTH = (function () {
  const KEY = "bmb_session";
  const DEMO_AUTOSTART_KEY = "bmb_dashboard_demo_autostart";
  const NOTICE_KEY = "bmb_auth_notice";
  let expiryTimer = null;

  function login(response) {
    const expiresAt = Date.parse(response && response.expiresAt);
    if (!response || !response.token || !response.user || !Number.isFinite(expiresAt) || expiresAt <= Date.now()) {
      clear();
      throw new Error("The server returned an invalid sign-in session. Please try again.");
    }
    const session = {
      token: response.token,
      ...response.user,
      expiresAt: response.expiresAt,
      loginAt: Date.now()
    };
    sessionStorage.setItem(KEY, JSON.stringify(session));
    scheduleExpiry(response.expiresAt);
    return session;
  }

  async function logout() {
    const session = getSession();
    clear();
    if (!session || !session.token) return;

    const controller = new AbortController();
    const timeout = window.setTimeout(() => controller.abort(), 3000);
    try {
      await window.BMB_API.logout(session.token, controller.signal);
    } catch (error) {
      if (controller.signal.aborted) {
        throw new Error("Local sign-out completed, but the server did not confirm revocation. The session will expire automatically.");
      }
      throw error;
    } finally {
      window.clearTimeout(timeout);
    }
  }

  function clear() {
    window.clearTimeout(expiryTimer);
    expiryTimer = null;
    sessionStorage.removeItem(KEY);
    sessionStorage.removeItem(DEMO_AUTOSTART_KEY);
    sessionStorage.removeItem(NOTICE_KEY);
  }

  function setNotice(message) {
    sessionStorage.setItem(NOTICE_KEY, message);
  }

  function consumeNotice() {
    const message = sessionStorage.getItem(NOTICE_KEY);
    sessionStorage.removeItem(NOTICE_KEY);
    return message;
  }

  function extendSession(expiresAt) {
    const session = getSession();
    if (!session || !expiresAt) return;
    const expiry = Date.parse(expiresAt);
    if (!Number.isFinite(expiry) || expiry <= Date.now()) {
      clear();
      redirectProtectedPage();
      return;
    }
    session.expiresAt = expiresAt;
    sessionStorage.setItem(KEY, JSON.stringify(session));
    scheduleExpiry(expiresAt);
  }

  function scheduleExpiry(expiresAt) {
    window.clearTimeout(expiryTimer);
    const expiry = Date.parse(expiresAt);
    if (!Number.isFinite(expiry)) return;
    expiryTimer = window.setTimeout(() => {
      if (!getSession()) redirectProtectedPage();
    }, Math.max(0, expiry - Date.now()));
  }

  function redirectProtectedPage() {
    if (["dashboard.html", "payment.html"].some(page => window.location.pathname.endsWith(page))) {
      setNotice("Your session expired. Please sign in again.");
      window.location.replace("index.html");
    }
  }

  function enforceHomeOnHistory() {
    history.pushState({ protectedPage: true }, "", window.location.href);
    window.addEventListener("popstate", () => window.location.replace("index.html"));
    window.addEventListener("pageshow", event => {
      const navigation = performance.getEntriesByType("navigation")[0];
      if (event.persisted || (navigation && navigation.type === "back_forward")) {
        window.location.replace("index.html");
      }
    });
  }

  function getSession() {
    try {
      const raw = sessionStorage.getItem(KEY);
      const session = raw ? JSON.parse(raw) : null;
      if (session) {
        const expiry = Date.parse(session.expiresAt);
        if (!session.token || !Number.isFinite(expiry) || expiry <= Date.now()) {
          clear();
          return null;
        }
        scheduleExpiry(session.expiresAt);
      }
      return session;
    } catch {
      clear();
      return null;
    }
  }

  function isLoggedIn() {
    const session = getSession();
    return !!(session && session.token);
  }

  function permissions() {
    const session = getSession();
    return session && window.BMB_SEED.permissions[session.role];
  }

  function canAccessDashboard() {
    const currentPermissions = permissions();
    return !!(currentPermissions && currentPermissions.dashboard);
  }

  function canRunTests() {
    const currentPermissions = permissions();
    return !!(currentPermissions && currentPermissions.runTests);
  }

  function canApproveProfiles() {
    const currentPermissions = permissions();
    return !!(currentPermissions && currentPermissions.approveProfiles);
  }

  function canViewCoordination() {
    const currentPermissions = permissions();
    return !!(currentPermissions && currentPermissions.viewCoordination);
  }

  function canViewSecurity() {
    const currentPermissions = permissions();
    return !!(currentPermissions && currentPermissions.viewSecurity);
  }

  function requireAuth(redirectTo = "index.html") {
    if (!isLoggedIn() || !canAccessDashboard()) {
      window.location.replace(redirectTo);
      return false;
    }
    return true;
  }

  return {
    login,
    logout,
    clear,
    setNotice,
    consumeNotice,
    extendSession,
    enforceHomeOnHistory,
    getSession,
    isLoggedIn,
    canAccessDashboard,
    canRunTests,
    canApproveProfiles,
    canViewCoordination,
    canViewSecurity,
    requireAuth
  };
})();
