/**
 * BMB Auth + Session (frontend only)
 */
window.BMB_AUTH = (function () {
  const KEY = "bmb_session";

  function login(user) {
    const session = {
      id: user.id,
      name: user.name,
      email: user.email,
      role: user.role,
      branchId: user.branchId || null,
      loginAt: Date.now()
    };
    localStorage.setItem(KEY, JSON.stringify(session));
    return session;
  }

  function logout() {
    localStorage.removeItem(KEY);
  }

  function getSession() {
    try {
      const raw = localStorage.getItem(KEY);
      return raw ? JSON.parse(raw) : null;
    } catch {
      return null;
    }
  }

  function isLoggedIn() {
    return !!getSession();
  }

  function canAccessDashboard() {
    const s = getSession();
    if (!s) return false;
    const perms = window.BMB_SEED.permissions[s.role];
    return perms && perms.dashboard === true;
  }

  function canRunTests() {
    const s = getSession();
    if (!s) return false;
    const perms = window.BMB_SEED.permissions[s.role];
    return perms && perms.runTests === true;
  }

  function canApproveProfiles() {
    const s = getSession();
    if (!s) return false;
    const perms = window.BMB_SEED.permissions[s.role];
    return perms && perms.approveProfiles === true;
  }

  function requireAuth(redirectTo = "index.html") {
    if (!isLoggedIn() || !canAccessDashboard()) {
      window.location.href = redirectTo;
      return false;
    }
    return true;
  }

  return { login, logout, getSession, isLoggedIn, canAccessDashboard, canRunTests, canApproveProfiles, requireAuth };
})();
