window.BMB_AUTH = (function () {
  const KEY = "bmb_session";

  function login(response) {
    const session = {
      token: response.token,
      ...response.user,
      loginAt: Date.now()
    };
    localStorage.setItem(KEY, JSON.stringify(session));
    return session;
  }

  async function logout() {
    try {
      await window.BMB_API.logout();
    } finally {
      clear();
    }
  }

  function clear() {
    localStorage.removeItem(KEY);
  }

  function getSession() {
    try {
      const raw = localStorage.getItem(KEY);
      return raw ? JSON.parse(raw) : null;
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

  function requireAuth(redirectTo = "index.html") {
    if (!isLoggedIn() || !canAccessDashboard()) {
      window.location.href = redirectTo;
      return false;
    }
    return true;
  }

  return {
    login,
    logout,
    clear,
    getSession,
    isLoggedIn,
    canAccessDashboard,
    canRunTests,
    canApproveProfiles,
    requireAuth
  };
})();
