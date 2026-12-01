window.BMB_AUTH = (function () {
  const KEY = "bmb_session";

  function login(response) {
    const session = {
      token: response.token,
      ...response.user,
      expiresAt: response.expiresAt,
      loginAt: Date.now()
    };
    sessionStorage.setItem(KEY, JSON.stringify(session));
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
    sessionStorage.removeItem(KEY);
  }

  function getSession() {
    try {
      const raw = sessionStorage.getItem(KEY);
      const session = raw ? JSON.parse(raw) : null;
      if (session && session.expiresAt && Date.parse(session.expiresAt) <= Date.now()) {
        clear();
        return null;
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
    canViewCoordination,
    canViewSecurity,
    requireAuth
  };
})();
