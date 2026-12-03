window.BMB_API = (function () {
  async function request(path, options = {}) {
    const headers = new Headers(options.headers || {});
    headers.set("Accept", "application/json");
    if (options.body !== undefined) headers.set("Content-Type", "application/json");
    const session = window.BMB_AUTH && window.BMB_AUTH.getSession();
    if (session && session.token) headers.set("Authorization", `Bearer ${session.token}`);

    let response;
    try {
      response = await fetch(`/api/v1${path}`, {
        ...options,
        headers,
        body: options.body === undefined ? undefined : JSON.stringify(options.body)
      });
    } catch (error) {
      throw new Error("Cannot reach the banking API. Start the backend and try again.");
    }

    const data = response.status === 204 ? null : await response.json().catch(() => null);
    if (!response.ok) {
      if (response.status === 401 && session && window.BMB_AUTH) {
        window.BMB_AUTH.clear();
        if (["dashboard.html", "payment.html"]
          .some(page => window.location.pathname.endsWith(page))) {
          window.BMB_AUTH.setNotice("Your sign-in session could not be verified by the server. Please sign in again.");
          window.location.replace("index.html");
        }
      }
      throw new Error(data && data.message ? data.message : `Request failed (${response.status})`);
    }
    if (window.BMB_AUTH) {
      window.BMB_AUTH.extendSession(response.headers.get("X-Session-Expires-At"));
    }
    return data;
  }

  return {
    login: (identity, password) => request("/auth/login", {
      method: "POST",
      body: { identity, password }
    }),
    logout: (token, signal) => request("/auth/logout", {
      method: "POST",
      headers: token ? { Authorization: `Bearer ${token}` } : {},
      signal
    }),
    branches: () => request("/branches"),
    submitProfile: (profile) => request("/profiles", { method: "POST", body: profile }),
    pendingProfiles: (status = "PENDING") => request(`/profiles?status=${encodeURIComponent(status)}`),
    decideProfile: (requestId, decision) => request(`/profiles/${encodeURIComponent(requestId)}/decision`, {
      method: "POST",
      body: { decision }
    }),
    accounts: (limit = 100, branchId = "") => {
      const params = new URLSearchParams({ limit: String(limit) });
      if (branchId) params.set("branchId", branchId);
      return request(`/accounts?${params.toString()}`);
    },
    updateAccountStatus: (accountId, status) => request(`/accounts/${encodeURIComponent(accountId)}/status`, {
      method: "POST",
      body: { status }
    }),
    submitAccountControlRequest: (accountId, requestType, reason) =>
      request(`/accounts/${encodeURIComponent(accountId)}/requests`, {
        method: "POST",
        body: { requestType, reason }
      }),
    accountControlRequests: (status = "PENDING") =>
      request(`/accounts/requests?status=${encodeURIComponent(status)}`),
    decideAccountControlRequest: (requestId, decision) =>
      request(`/accounts/requests/${encodeURIComponent(requestId)}/decision`, {
        method: "POST",
        body: { decision }
      }),
    transactions: (limit = 100, filters = {}) => {
      const params = new URLSearchParams({ limit: String(limit) });
      if (filters.search) params.set("search", filters.search);
      if (filters.type) params.set("type", filters.type);
      if (filters.status) params.set("status", filters.status);
      if (filters.scope) params.set("scope", filters.scope);
      return request(`/transactions?${params.toString()}`);
    },
    summary: (scope = "") => request(scope ? `/dashboard/summary?scope=${encodeURIComponent(scope)}` : "/dashboard/summary"),
    cashflow: (scope = "") => request(scope ? `/dashboard/cashflow?scope=${encodeURIComponent(scope)}` : "/dashboard/cashflow"),
    runTest: (testId) => request(`/tests/${encodeURIComponent(testId)}`, { method: "POST" }),
    runAllTests: () => request("/tests/run-all", { method: "POST" }),
    testRuns: (limit = 50) => request(`/tests/runs?limit=${encodeURIComponent(limit)}`),
    createTransaction: (transaction) => request("/transactions", {
      method: "POST",
      body: transaction
    }),
    coordinationOverview: () => request("/coordination/overview"),
    runThreadsBenchmark: (txPerLevel = 2000) =>
      request(`/simulations/threads-benchmark?txPerLevel=${encodeURIComponent(txPerLevel)}`, { method: "POST" }),
    runBranchCoordination: (workers = 4, transactions = 500) =>
      request(`/simulations/branch-coordination?workers=${encodeURIComponent(workers)}&transactions=${encodeURIComponent(transactions)}`,
        { method: "POST" }),
    runSecurityChecks: () => request("/security/checks", { method: "POST" }),
    securityEvents: (limit = 40) => request(`/security/events?limit=${encodeURIComponent(limit)}`),
    auditFailures: (limit = 40) => request(`/audit/failures?limit=${encodeURIComponent(limit)}`),
    auditTrail: (limit = 40) => request(`/audit/trail?limit=${encodeURIComponent(limit)}`)
  };
})();
