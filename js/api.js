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
        if (window.location.pathname.endsWith("dashboard.html")) {
          window.location.href = "index.html";
        }
      }
      throw new Error(data && data.message ? data.message : `Request failed (${response.status})`);
    }
    return data;
  }

  return {
    login: (identity, password) => request("/auth/login", {
      method: "POST",
      body: { identity, password }
    }),
    logout: () => request("/auth/logout", { method: "POST" }),
    branches: () => request("/branches"),
    submitProfile: (profile) => request("/profiles", { method: "POST", body: profile }),
    pendingProfiles: () => request("/profiles"),
    decideProfile: (requestId, decision) => request(`/profiles/${encodeURIComponent(requestId)}/decision`, {
      method: "POST",
      body: { decision }
    }),
    accounts: (limit = 20) => request(`/accounts?limit=${encodeURIComponent(limit)}`),
    transactions: (limit = 20) => request(`/transactions?limit=${encodeURIComponent(limit)}`),
    summary: () => request("/dashboard/summary"),
    runTest: (testId) => request(`/tests/${encodeURIComponent(testId)}`, { method: "POST" }),
    createTransaction: (transaction) => request("/transactions", {
      method: "POST",
      body: transaction
    })
  };
})();
