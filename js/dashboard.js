(function () {
  if (!window.BMB_AUTH.requireAuth("index.html")) return;

  const session = window.BMB_AUTH.getSession();
  const permissions = window.BMB_SEED.permissions[session.role];
  if (!permissions) {
    window.BMB_AUTH.clear();
    window.location.href = "index.html";
    return;
  }

  const setText = (id, value) => {
    const element = document.getElementById(id);
    if (element) element.textContent = value;
  };
  setText("userName", session.name);
  setText("userRole", session.role.replace("_", " "));
  setText("userAvatar", session.name.split(" ").map(part => part[0]).join("").slice(0, 2));
  if (permissions.runTests) document.getElementById("navTests").style.display = "flex";
  if (permissions.approveProfiles) document.getElementById("navApprovals").style.display = "flex";

  function toast(message, type = "info") {
    const container = document.getElementById("toastContainer");
    const element = document.createElement("div");
    const icon = document.createElement("span");
    const text = document.createElement("span");
    element.className = `toast ${type}`;
    icon.textContent = type === "success" ? "✓" : type === "error" ? "✕" : "ℹ";
    text.textContent = message;
    element.append(icon, text);
    container.appendChild(element);
    setTimeout(() => {
      element.style.opacity = "0";
      setTimeout(() => element.remove(), 300);
    }, 4000);
  }

  function formatINR(amount) {
    return "₹" + Number(amount).toLocaleString("en-IN", {
      minimumFractionDigits: 2,
      maximumFractionDigits: 2
    });
  }

  function formatTime(value) {
    if (!value) return "—";
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? "—" : date.toLocaleString("en-IN");
  }

  function addCell(row, value, className) {
    const cell = document.createElement("td");
    cell.textContent = value == null ? "—" : String(value);
    if (className) cell.className = className;
    row.appendChild(cell);
    return cell;
  }

  function transactionAccountLabel(transaction) {
    if (transaction.type === "TRANSFER") {
      return `${transaction.sourceAccountId} → ${transaction.destinationAccountId}`;
    }
    return transaction.type === "DEPOSIT"
      ? transaction.destinationAccountId
      : transaction.sourceAccountId;
  }

  function renderTransactionRow(transaction) {
    const row = document.createElement("tr");
    addCell(row, transaction.transactionId, "transaction-id");
    addCell(row, transaction.type);
    addCell(row, transactionAccountLabel(transaction));
    addCell(row, formatINR(transaction.amount), "transaction-amount");
    const status = addCell(row, transaction.status);
    status.innerHTML = "";
    const badge = document.createElement("span");
    badge.className = `status-badge ${String(transaction.status).toLowerCase()}`;
    badge.textContent = transaction.status;
    status.appendChild(badge);
    addCell(row, formatTime(transaction.createdAt));
    return row;
  }

  function renderTransactions(transactions) {
    const recentBody = document.getElementById("txTableBody");
    const allBody = document.getElementById("allTxTableBody");
    const recent = transactions.slice(0, 12);
    recentBody.replaceChildren(...recent.map(renderTransactionRow));
    allBody.replaceChildren(...transactions.map(renderTransactionRow));

    const feed = document.getElementById("liveFeed");
    feed.replaceChildren(...recent.slice(0, 10).map(transaction => {
      const item = document.createElement("div");
      const icon = document.createElement("div");
      const content = document.createElement("div");
      const title = document.createElement("div");
      const meta = document.createElement("div");
      const amount = document.createElement("div");
      item.className = "feed-item";
      icon.className = `feed-icon ${String(transaction.status).toLowerCase()}`;
      icon.textContent = transaction.status === "SUCCESS" ? "✓" : transaction.status === "FAILED" ? "✕" : "!";
      content.className = "feed-content";
      title.className = "feed-title";
      title.textContent = `${transaction.type} · ${transaction.transactionId}`;
      meta.className = "feed-meta";
      meta.textContent = `${transactionAccountLabel(transaction)} · ${formatTime(transaction.createdAt)}`;
      amount.className = "feed-amount";
      amount.textContent = formatINR(transaction.amount);
      content.append(title, meta);
      item.append(icon, content, amount);
      return item;
    }));
  }

  async function refreshTransactions() {
    const transactions = await window.BMB_API.transactions(50);
    renderTransactions(transactions);
  }

  async function refreshSummary() {
    const summary = await window.BMB_API.summary();
    setText("metricTotal", Number(summary.total).toLocaleString("en-IN"));
    setText("metricSuccess", Number(summary.successful).toLocaleString("en-IN"));
    setText("metricFailed", (Number(summary.failed) + Number(summary.rejected)).toLocaleString("en-IN"));
    setText("metricTps", Number(summary.throughputPerMinute).toLocaleString("en-IN"));
    const successMetric = document.querySelector("#metricSuccess + .metric-change");
    if (successMetric) {
      const percent = summary.total ? (100 * summary.successful / summary.total).toFixed(1) : "0.0";
      successMetric.textContent = `${percent}%`;
    }
  }

  async function refreshOverview() {
    const results = await Promise.allSettled([refreshTransactions(), refreshSummary()]);
    const failure = results.find(result => result.status === "rejected");
    if (failure) toast(failure.reason.message, "error");
  }

  async function refreshAccounts() {
    const accounts = await window.BMB_API.accounts(100);
    const body = document.getElementById("custTableBody");
    body.replaceChildren(...accounts.map(account => {
      const row = document.createElement("tr");
      addCell(row, account.customerId);
      addCell(row, account.customerName);
      addCell(row, account.accountId);
      addCell(row, account.branchCode);
      addCell(row, formatINR(account.balance));
      const status = addCell(row, account.status);
      status.innerHTML = "";
      const badge = document.createElement("span");
      badge.className = `status-badge ${account.status === "ACTIVE" ? "success" : "failed"}`;
      badge.textContent = account.status;
      status.appendChild(badge);
      return row;
    }));
  }

  function renderChannels() {
    const grid = document.getElementById("channelGrid");
    const channels = permissions.channels || [];
    const icons = { ATM: "🏧", INTERNET: "🌐", MOBILE: "📱", BRANCH: "🏦", ALL: "⚡" };
    const descriptions = {
      ATM: "Cash withdrawal, balance enquiry, mini-statement",
      INTERNET: "Transfers, deposits, and statements",
      MOBILE: "Mobile self-service operations",
      BRANCH: "Counter operations and teller transactions",
      ALL: "Unrestricted access to every channel"
    };
    grid.replaceChildren(...channels.map(channel => {
      const card = document.createElement("div");
      const icon = document.createElement("div");
      const heading = document.createElement("h3");
      const description = document.createElement("p");
      card.className = "feature-card";
      icon.className = "feature-icon";
      icon.textContent = icons[channel] || "•";
      heading.textContent = channel;
      description.textContent = descriptions[channel] || "";
      card.append(icon, heading, description);
      return card;
    }));
  }

  async function runTest(id, button) {
    const result = document.getElementById(`result-${id}`);
    button.disabled = true;
    button.textContent = "Running…";
    result.style.display = "block";
    result.textContent = "Running against the database…";
    try {
      const outcome = await window.BMB_API.runTest(id);
      result.textContent = `${outcome.status}: ${outcome.message}`;
      result.style.color = outcome.status === "PASSED" ? "var(--success)" : "var(--danger)";
      toast(`${id} ${outcome.status.toLowerCase()}`, outcome.status === "PASSED" ? "success" : "error");
      await refreshOverview();
    } catch (error) {
      result.textContent = error.message;
      result.style.color = "var(--danger)";
      toast(error.message, "error");
    } finally {
      button.disabled = false;
      button.textContent = "Run Again";
    }
  }

  function renderTests() {
    const list = document.getElementById("testList");
    list.replaceChildren(...window.BMB_SEED.testCases.map(testCase => {
      const card = document.createElement("div");
      const header = document.createElement("div");
      const details = document.createElement("div");
      const title = document.createElement("div");
      const category = document.createElement("span");
      const button = document.createElement("button");
      const description = document.createElement("p");
      const result = document.createElement("div");
      card.className = "test-card";
      card.id = `tc-${testCase.id}`;
      header.className = "test-header";
      title.append(document.createTextNode(`${testCase.id} · ${testCase.name} `));
      category.className = "status-badge";
      category.textContent = testCase.category;
      title.appendChild(category);
      button.className = "btn btn-primary btn-sm run-test-btn";
      button.textContent = "Run Test";
      button.addEventListener("click", () => runTest(testCase.id, button));
      header.append(title, button);
      description.textContent = testCase.desc;
      description.style.cssText = "font-size:13px;color:var(--text-muted);margin-top:8px";
      result.id = `result-${testCase.id}`;
      result.style.cssText = "display:none;margin-top:10px;font-size:13px";
      card.append(header, description, result);
      return card;
    }));
  }

  async function renderApprovals() {
    const list = document.getElementById("approvalList");
    const profiles = await window.BMB_API.pendingProfiles();
    if (profiles.length === 0) {
      list.textContent = "No pending profile requests.";
      return;
    }
    list.replaceChildren(...profiles.map(profile => {
      const card = document.createElement("div");
      const details = document.createElement("div");
      const actions = document.createElement("div");
      const name = document.createElement("strong");
      const meta = document.createElement("span");
      card.className = "panel";
      card.style.marginBottom = "12px";
      name.textContent = profile.name;
      details.append(name, document.createTextNode(` · ${profile.email}`));
      meta.textContent = `Role: ${profile.requestedRole} · Branch: ${profile.branchName}`;
      meta.style.cssText = "display:block;font-size:13px;color:var(--text-muted)";
      details.appendChild(meta);
      actions.style.display = "flex";
      actions.style.gap = "8px";
      ["APPROVE", "REJECT"].forEach(decision => {
        const button = document.createElement("button");
        button.className = decision === "APPROVE" ? "btn btn-primary btn-sm" : "btn btn-ghost btn-sm";
        button.textContent = decision === "APPROVE" ? "Approve" : "Reject";
        button.addEventListener("click", async () => {
          button.disabled = true;
          try {
            const result = await window.BMB_API.decideProfile(profile.requestId, decision);
            const message = result.temporaryPassword
              ? `Approved. New user: ${result.userId}; temporary password: ${result.temporaryPassword}`
              : "Profile request rejected.";
            toast(message, decision === "APPROVE" ? "success" : "info");
            await renderApprovals();
          } catch (error) {
            button.disabled = false;
            toast(error.message, "error");
          }
        });
        actions.appendChild(button);
      });
      card.append(details, actions);
      return card;
    }));
  }

  const viewTitles = {
    overview: "Transaction Engine Overview",
    channels: "Channel Access",
    tests: "Investigator Test Simulator",
    approvals: "Profile Approvals",
    accounts: "Customer Accounts",
    transactions: "Transaction History"
  };
  const views = Object.keys(viewTitles);

  function showView(name) {
    views.forEach(view => {
      const element = document.getElementById(`view-${view}`);
      if (element) element.style.display = view === name ? "block" : "none";
    });
    document.querySelectorAll(".nav-item[data-view]").forEach(item => {
      item.classList.toggle("active", item.dataset.view === name);
    });
    setText("pageTitle", viewTitles[name] || name);
    if (name === "channels") renderChannels();
    if (name === "tests") renderTests();
    if (name === "approvals") renderApprovals().catch(error => toast(error.message, "error"));
    if (name === "accounts") refreshAccounts().catch(error => toast(error.message, "error"));
    if (name === "transactions") refreshTransactions().catch(error => toast(error.message, "error"));
  }

  document.querySelectorAll(".nav-item[data-view]").forEach(item => {
    item.addEventListener("click", () => showView(item.dataset.view));
  });
  document.getElementById("signOutBtn").addEventListener("click", async () => {
    try {
      await window.BMB_AUTH.logout();
    } catch (error) {
      toast(error.message, "error");
      window.BMB_AUTH.clear();
    } finally {
      window.location.href = "index.html";
    }
  });

  function updateClock() {
    setText("clock", new Date().toLocaleString("en-IN", {
      weekday: "short", day: "numeric", month: "short",
      hour: "2-digit", minute: "2-digit", second: "2-digit"
    }));
  }
  updateClock();
  setInterval(updateClock, 1000);
  document.getElementById("workerStatus").textContent =
    "Transactions are processed by database-backed service workers; throughput reflects the previous minute.";

  const modal = document.getElementById("txModal");
  const form = document.getElementById("txForm");
  const typeSelect = document.getElementById("txType");
  const submitButton = form.querySelector('[type="submit"]');

  function syncTransactionFields() {
    const type = typeSelect.value;
    const sourceVisible = type !== "DEPOSIT";
    const destinationVisible = type !== "WITHDRAWAL";
    document.getElementById("sourceGroup").style.display = sourceVisible ? "block" : "none";
    document.getElementById("destGroup").style.display = destinationVisible ? "block" : "none";
    document.getElementById("sourceAccount").required = sourceVisible;
    document.getElementById("destAccount").required = destinationVisible;
    setText("modalTitle", type === "DEPOSIT" ? "New Deposit" : type === "WITHDRAWAL" ? "New Withdrawal" : "New Transfer");
  }

  function openModal(type) {
    typeSelect.value = type || "TRANSFER";
    syncTransactionFields();
    modal.classList.add("open");
  }
  function closeModal() {
    modal.classList.remove("open");
  }
  document.getElementById("openTransferBtn").addEventListener("click", () => openModal("TRANSFER"));
  document.getElementById("closeModal").addEventListener("click", closeModal);
  document.getElementById("cancelModal").addEventListener("click", closeModal);
  modal.addEventListener("click", event => {
    if (event.target === modal) closeModal();
  });
  typeSelect.addEventListener("change", syncTransactionFields);
  document.querySelectorAll(".action-btn").forEach(button => {
    button.addEventListener("click", () => {
      const action = button.dataset.action.toUpperCase();
      openModal(action === "WITHDRAW" ? "WITHDRAWAL" : action);
    });
  });

  form.addEventListener("submit", async event => {
    event.preventDefault();
    const type = typeSelect.value;
    const transactionId = document.getElementById("txnId").value.trim()
      || (window.crypto.randomUUID ? `TXN-${window.crypto.randomUUID()}` : `TXN-${Date.now()}-${Math.random().toString(16).slice(2)}`);
    const transaction = {
      transactionId,
      type,
      sourceAccountId: type === "DEPOSIT" ? null : document.getElementById("sourceAccount").value.trim(),
      destinationAccountId: type === "WITHDRAWAL" ? null : document.getElementById("destAccount").value.trim(),
      amount: Number(document.getElementById("amount").value),
      channel: "BRANCH"
    };
    submitButton.disabled = true;
    submitButton.textContent = "Processing…";
    try {
      const result = await window.BMB_API.createTransaction(transaction);
      if (result.status === "SUCCESS") {
        toast(`${result.type} of ${formatINR(result.amount)} completed`, "success");
      } else {
        toast(`${result.status}: ${result.reason}`, "error");
      }
      form.reset();
      closeModal();
      await refreshOverview();
      if (document.getElementById("view-accounts").style.display !== "none") {
        await refreshAccounts();
      }
    } catch (error) {
      toast(error.message, "error");
    } finally {
      submitButton.disabled = false;
      submitButton.textContent = "Execute Securely";
      syncTransactionFields();
    }
  });

  const sideOrb = document.getElementById("sideOrb");
  if (sideOrb) {
    const context = sideOrb.getContext("2d");
    let time = 0;
    (function drawOrb() {
      time += 0.05;
      context.clearRect(0, 0, 32, 32);
      const gradient = context.createRadialGradient(16, 16, 1, 16, 16, 14);
      gradient.addColorStop(0, `hsl(${25 + Math.sin(time) * 12}, 95%, 60%)`);
      gradient.addColorStop(0.6, "hsl(270, 70%, 50%)");
      gradient.addColorStop(1, "transparent");
      context.fillStyle = gradient;
      context.beginPath();
      context.arc(16, 16, 14, 0, Math.PI * 2);
      context.fill();
      requestAnimationFrame(drawOrb);
    })();
  }

  renderChannels();
  refreshOverview();
  setInterval(() => {
    if (document.visibilityState === "visible") refreshOverview();
  }, 10000);
})();
