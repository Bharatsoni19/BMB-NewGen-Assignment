(function () {
  if (!window.BMB_AUTH.requireAuth("index.html")) return;

  const SVG_NS = "http://www.w3.org/2000/svg";
  const session = window.BMB_AUTH.getSession();
  const permissions = window.BMB_SEED.permissions[session.role];
  if (!permissions) {
    window.BMB_AUTH.clear();
    window.location.replace("index.html");
    return;
  }

  const isStaff = session.role === "MANAGER" || session.role === "IT";
  const scopeParam = isStaff ? "coordination" : "";

  const setText = (id, value) => {
    const element = document.getElementById(id);
    if (element) element.textContent = value;
  };

  setText("userName", session.name);
  setText("userRole", session.role.replace("_", " "));
  setText("userAvatar", session.name.split(" ").map(part => part[0]).join("").slice(0, 2));

  if (isStaff) {
    document.getElementById("navChannels").style.display = "flex";
    document.getElementById("managerCashflow").style.display = "block";
    document.getElementById("accountBranchFilterWrap").style.display = "block";
    document.getElementById("navAccountRequests").style.display = "flex";
  }
  if (!permissions.manageTransactions) {
    document.getElementById("openTransferBtn").style.display = "none";
    document.getElementById("quickActionsBar").style.display = "none";
  }
  if (permissions.runTests) document.getElementById("navTests").style.display = "flex";
  if (permissions.approveProfiles) document.getElementById("navApprovals").style.display = "flex";
  if (permissions.viewCoordination) document.getElementById("navCoordination").style.display = "flex";
  if (permissions.viewSecurity) document.getElementById("navSecurity").style.display = "flex";

  const channelSelect = document.getElementById("txChannel");
  if (channelSelect && Array.isArray(permissions.channels)) {
    channelSelect.replaceChildren(...permissions.channels.map(ch => {
      const opt = document.createElement("option");
      opt.value = ch;
      opt.textContent = ch === "INTERNET" ? "Internet Banking" : ch === "MOBILE" ? "Mobile Banking" : ch;
      return opt;
    }));
    channelSelect.value = session.role === "CUSTOMER" ? "INTERNET" : "BRANCH";
  }

  function svgEl(tag, attrs = {}, text = null) {
    const el = document.createElementNS(SVG_NS, tag);
    Object.entries(attrs).forEach(([k, v]) => el.setAttribute(k, String(v)));
    if (text !== null) el.textContent = text;
    return el;
  }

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

  function formatCompactINR(amount) {
    const num = Number(amount || 0);
    if (num >= 100000) return `₹${(num / 100000).toFixed(2)}L`;
    if (num >= 1000) return `₹${(num / 1000).toFixed(1)}k`;
    return `₹${num.toFixed(0)}`;
  }

  function formatTime(value) {
    if (!value) return "—";
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? "—" : date.toLocaleString("en-IN");
  }

  let demoBalance = 10000;
  let demoCount = 0;
  let demoTimer = null;
  const demoActivity = document.getElementById("demoActivity");
  const demoStatus = document.getElementById("demoRunStatus");
  const startDemoButton = document.getElementById("startDemoSimulation");
  const stopDemoButton = document.getElementById("stopDemoSimulation");

  function addDemoTransaction() {
    const actions = ["DEPOSIT", "WITHDRAWAL", "TRANSFER"];
    let action = actions[Math.floor(Math.random() * actions.length)];
    let amount = Math.floor(Math.random() * 800) + 200;
    if (action !== "DEPOSIT" && demoBalance - amount <= 5000) action = "DEPOSIT";

    if (action === "DEPOSIT") {
      demoBalance += amount;
    } else {
      demoBalance -= amount;
    }

    demoCount += 1;
    setText("demoVirtualBalance", formatINR(demoBalance));
    setText("demoTransactionCount", String(demoCount));
    const row = document.createElement("tr");
    [
      `LOCAL-DEMO-${String(demoCount).padStart(6, "0")}`,
      action,
      formatINR(amount),
      action === "TRANSFER" ? `DEMO-CUS-${String((demoCount % 20) + 1).padStart(3, "0")}` : "—",
      "SIMULATED",
      new Date().toLocaleTimeString("en-IN")
    ].forEach(value => addCell(row, value));
    demoActivity.prepend(row);
    while (demoActivity.children.length > 12) demoActivity.lastElementChild.remove();
  }

  function startDemoSimulation() {
    if (demoTimer !== null) return;
    demoStatus.textContent = "Running";
    demoStatus.classList.add("is-running");
    startDemoButton.disabled = true;
    stopDemoButton.disabled = false;
    addDemoTransaction();
    demoTimer = window.setInterval(addDemoTransaction, 1500);
  }

  function stopDemoSimulation() {
    if (demoTimer !== null) {
      window.clearInterval(demoTimer);
      demoTimer = null;
    }
    demoStatus.textContent = "Stopped";
    demoStatus.classList.remove("is-running");
    startDemoButton.disabled = false;
    stopDemoButton.disabled = true;
  }

  startDemoButton.addEventListener("click", startDemoSimulation);
  stopDemoButton.addEventListener("click", stopDemoSimulation);
  window.addEventListener("pagehide", stopDemoSimulation);

  function addCell(row, value, className) {
    const cell = document.createElement("td");
    cell.textContent = value == null ? "—" : String(value);
    if (className) cell.className = className;
    row.appendChild(cell);
    return cell;
  }

  function badgeCell(row, statusText, badgeClass) {
    const cell = document.createElement("td");
    const badge = document.createElement("span");
    badge.className = `status-badge ${badgeClass}`;
    badge.textContent = statusText;
    cell.appendChild(badge);
    row.appendChild(cell);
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
    const receiver = transaction.destinationAccountId
      ? [transaction.receiverName, transaction.destinationAccountId, transaction.receiverBranchCode]
        .filter(Boolean).join(" · ")
      : "—";
    addCell(row, receiver);
    addCell(row, formatINR(transaction.amount), "transaction-amount");
    badgeCell(row, transaction.status, String(transaction.status).toLowerCase());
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
    const transactions = await window.BMB_API.transactions(100, {
      search: document.getElementById("transactionSearch").value.trim(),
      type: document.getElementById("transactionTypeFilter").value,
      status: document.getElementById("transactionStatusFilter").value,
      scope: scopeParam
    });
    renderTransactions(transactions);
  }

  async function refreshSummary() {
    const summary = await window.BMB_API.summary(scopeParam);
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

  async function refreshCashflow() {
    if (!isStaff) return;
    const cashflow = await window.BMB_API.cashflow(scopeParam);
    setText("cashflowDeposits", formatINR(cashflow.deposits));
    setText("cashflowWithdrawals", formatINR(cashflow.withdrawals));
    setText("cashflowNet", formatINR(cashflow.net));
  }

  async function refreshOverview() {
    const results = await Promise.allSettled([refreshTransactions(), refreshSummary(), refreshCashflow()]);
    const failure = results.find(result => result.status === "rejected");
    if (failure) toast(failure.reason.message, "error");
  }

  async function refreshAccounts() {
    const branchSelect = document.getElementById("accountBranchFilter");
    const branchId = isStaff && branchSelect ? branchSelect.value : "";
    const accounts = await window.BMB_API.accounts(200, branchId);
    if (session.role === "CUSTOMER" && accounts.length > 0) {
      document.getElementById("sourceAccount").value = accounts[0].accountId;
      document.getElementById("destAccount").value = accounts[0].accountId;
    }
    const body = document.getElementById("custTableBody");
    body.replaceChildren(...accounts.map(account => {
      const row = document.createElement("tr");
      if (account.status === "BLOCKED" || account.status === "INACTIVE" || account.transactionsBlocked) {
        row.classList.add("account-blocked-row");
      } else if (account.status === "RECEIVE_ONLY") {
        row.classList.add("account-receive-only-row");
      }
      addCell(row, account.customerId);
      addCell(row, account.customerName);
      addCell(row, account.customerEmail);
      addCell(row, account.accountId);
      addCell(row, account.branchCode);
      addCell(row, formatINR(account.balance));
      const displayedStatus = account.transactionsBlocked
        ? `${account.status.replace("_", " ")} · transactions blocked`
        : account.status.replace("_", " ");
      badgeCell(row, displayedStatus, account.status === "ACTIVE" && !account.transactionsBlocked ? "success"
        : account.status === "RECEIVE_ONLY" ? "rejected" : "failed");
      const actions = document.createElement("td");
      actions.className = "account-controls";
      if (session.role === "CUSTOMER") {
        const accountAction = account.status === "ACTIVE" ? "BLOCK_ACCOUNT" : "UNBLOCK_ACCOUNT";
        const transactionAction = account.transactionsBlocked ? "UNBLOCK_TRANSACTIONS" : "BLOCK_TRANSACTIONS";
        actions.append(
          controlRequestButton(account, accountAction, accountAction === "BLOCK_ACCOUNT" ? "Request block" : "Request unblock"),
          controlRequestButton(account, transactionAction,
            transactionAction === "BLOCK_TRANSACTIONS" ? "Request txn block" : "Request txn unblock")
        );
      } else {
        const statuses = ["BLOCKED", "ACTIVE"];
        if (session.role === "MANAGER") statuses.push("RECEIVE_ONLY");
        statuses.forEach(status => {
          if (account.status === status) return;
          const button = document.createElement("button");
          button.type = "button";
          button.className = "btn btn-ghost btn-sm";
          button.textContent = status === "RECEIVE_ONLY" ? "Receive only" : status === "BLOCKED" ? "Block" : "Unblock";
          button.addEventListener("click", async () => {
            try {
              const label = status === "RECEIVE_ONLY" ? "open this account for deposits only"
                : status.toLowerCase() + " this account";
              if (!window.confirm(`Are you sure you want to ${label}?`)) return;
              await window.BMB_API.updateAccountStatus(account.accountId, status);
              toast(`Account ${account.accountId} is now ${status.replace("_", " ").toLowerCase()}`, "success");
              await refreshAccounts();
            } catch (error) {
              toast(error.message, "error");
            }
          });
          actions.appendChild(button);
        });
      }
      row.appendChild(actions);
      return row;
    }));
  }

  function controlRequestButton(account, requestType, label) {
    const button = document.createElement("button");
    button.type = "button";
    button.className = "btn btn-ghost btn-sm";
    button.textContent = label;
    button.addEventListener("click", async () => {
      try {
        await window.BMB_API.submitAccountControlRequest(
          account.accountId,
          requestType,
          "Customer request submitted from dashboard"
        );
        toast("Request submitted for manager review", "success");
      } catch (error) {
        toast(error.message, "error");
      }
    });
    return button;
  }

  async function refreshAccountRequests() {
    const requests = await window.BMB_API.accountControlRequests("PENDING");
    const body = document.getElementById("accountRequestsBody");
    body.replaceChildren(...requests.map(request => {
      const row = document.createElement("tr");
      addCell(row, request.requestId, "transaction-id");
      addCell(row, `${request.customerName} (${request.customerId})`);
      addCell(row, request.accountId);
      addCell(row, request.requestType.replaceAll("_", " "));
      addCell(row, request.reason);
      addCell(row, formatTime(request.requestedAt));
      const actionCell = document.createElement("td");
      if (request.status === "PENDING" && session.role === "MANAGER") {
        ["APPROVE", "REJECT"].forEach(decision => {
          const button = document.createElement("button");
          button.type = "button";
          button.className = decision === "APPROVE" ? "btn btn-primary btn-sm" : "btn btn-ghost btn-sm";
          button.textContent = decision === "APPROVE" ? "Approve" : "Reject";
          button.addEventListener("click", async () => {
            try {
              await window.BMB_API.decideAccountControlRequest(request.requestId, decision);
              toast(`Request ${decision.toLowerCase()}d`, "success");
              await Promise.all([refreshAccountRequests(), refreshAccounts()]);
            } catch (error) {
              toast(error.message, "error");
            }
          });
          actionCell.appendChild(button);
        });
      } else {
        actionCell.textContent = request.status;
      }
      row.appendChild(actionCell);
      return row;
    }));
    if (requests.length === 0) {
      const row = document.createElement("tr");
      const cell = document.createElement("td");
      cell.colSpan = 7;
      cell.textContent = "No pending account requests.";
      row.appendChild(cell);
      body.replaceChildren(row);
    }
  }

  async function refreshProfile() {
    setText("profileName", session.name);
    setText("profileId", session.id);
    setText("profileEmail", session.email);
    setText("profileRole", session.role.replace("_", " "));
    setText("profileBranch", session.branchId || "—");
    const container = document.getElementById("profileAccounts");
    if (session.role !== "CUSTOMER") {
      container.textContent = "Staff access is scoped by role and branch. No personal customer account is linked.";
      return;
    }
    const accounts = await window.BMB_API.accounts(20);
    container.replaceChildren(...accounts.map(account => {
      const details = document.createElement("div");
      [
        ["Account", account.accountId],
        ["Balance", formatINR(account.balance)],
        ["Branch code", account.branchCode],
        ["Account status", account.status.replace("_", " ")]
      ].forEach(([label, value]) => {
        const item = document.createElement("div");
        const term = document.createElement("dt");
        const description = document.createElement("dd");
        term.textContent = label;
        description.textContent = value;
        item.append(term, description);
        details.appendChild(item);
      });
      return details;
    }));
  }

  function renderBranchTopologySvg(branches, staff) {
    const svg = document.getElementById("svgBranchTopology");
    if (!svg) return;
    svg.replaceChildren();

    svg.appendChild(svgEl("rect", { x: 0, y: 0, width: 640, height: 380, rx: 12, fill: "#0e1118" }));
    const cx = 320;
    const cy = 175;
    const radius = 128;

    const branchList = branches && branches.length ? branches : [
      { branchId: "BR01", code: "MUM-C", customerAccounts: 20, totalBalance: 0, transactionCount: 0 },
      { branchId: "BR02", code: "DEL-C", customerAccounts: 20, totalBalance: 0, transactionCount: 0 },
      { branchId: "BR03", code: "BLR-MG", customerAccounts: 20, totalBalance: 0, transactionCount: 0 },
      { branchId: "BR04", code: "HYD-B", customerAccounts: 20, totalBalance: 0, transactionCount: 0 },
      { branchId: "BR05", code: "CHN-TN", customerAccounts: 20, totalBalance: 0, transactionCount: 0 }
    ];

    const coords = branchList.map((b, i) => {
      const angle = (-Math.PI / 2) + (i * 2 * Math.PI / branchList.length);
      return {
        ...b,
        x: cx + Math.cos(angle) * radius,
        y: cy + Math.sin(angle) * radius
      };
    });

    // Inter-branch coordination ring
    for (let i = 0; i < coords.length; i++) {
      const a = coords[i];
      const b = coords[(i + 1) % coords.length];
      svg.appendChild(svgEl("line", {
        x1: a.x, y1: a.y, x2: b.x, y2: b.y,
        stroke: "rgba(59,130,246,0.35)", "stroke-width": 1.5, "stroke-dasharray": "4 4"
      }));
      svg.appendChild(svgEl("line", {
        x1: cx, y1: cy, x2: a.x, y2: a.y,
        stroke: "rgba(249,115,22,0.5)", "stroke-width": 2
      }));
    }

    // 3 IT Sentinel Nodes at bottom bar
    const itStaff = (staff || []).filter(s => s.role === "IT");
    const itList = itStaff.length ? itStaff.slice(0, 3) : [
      { userId: "IT001", branchId: "BR01" },
      { userId: "IT002", branchId: "BR02" },
      { userId: "IT003", branchId: "BR03" }
    ];
    itList.forEach((it, idx) => {
      const ix = 140 + idx * 180;
      const iy = 344;
      svg.appendChild(svgEl("line", {
        x1: ix, y1: iy - 16, x2: cx, y2: cy + 28,
        stroke: "rgba(139,92,246,0.35)", "stroke-width": 1.2, "stroke-dasharray": "3 3"
      }));
      svg.appendChild(svgEl("rect", {
        x: ix - 58, y: iy - 16, width: 116, height: 30, rx: 15,
        fill: "#1b1630", stroke: "#8b5cf6", "stroke-width": 1.5
      }));
      svg.appendChild(svgEl("text", {
        x: ix, y: iy + 3, fill: "#e9d5ff", "font-size": 11, "font-weight": 600, "text-anchor": "middle"
      }, `${it.userId} · IT Audit`));
    });

    // Branch nodes
    coords.forEach(b => {
      svg.appendChild(svgEl("circle", {
        cx: b.x, cy: b.y, r: 34, fill: "#151a26", stroke: "#3b82f6", "stroke-width": 2
      }));
      svg.appendChild(svgEl("text", {
        x: b.x, y: b.y - 8, fill: "#fff", "font-size": 12, "font-weight": 700, "text-anchor": "middle"
      }, b.branchId));
      svg.appendChild(svgEl("text", {
        x: b.x, y: b.y + 7, fill: "#93c5fd", "font-size": 10, "text-anchor": "middle"
      }, `${b.customerAccounts} Cust`));
      svg.appendChild(svgEl("text", {
        x: b.x, y: b.y + 20, fill: "#22c55e", "font-size": 9.5, "text-anchor": "middle"
      }, `${formatCompactINR(b.totalBalance)} · ${b.transactionCount}tx`));
    });

    // Center Manager hub
    svg.appendChild(svgEl("circle", {
      cx, cy, r: 34, fill: "#27140d", stroke: "#f97316", "stroke-width": 2.5
    }));
    svg.appendChild(svgEl("text", {
      x: cx, y: cy - 4, fill: "#fff", "font-size": 12, "font-weight": 800, "text-anchor": "middle"
    }, "MGR001"));
    svg.appendChild(svgEl("text", {
      x: cx, y: cy + 12, fill: "#fdba74", "font-size": 9.5, "text-anchor": "middle"
    }, "Coordinator"));
  }

  function renderThreadsChartSvg(metrics) {
    const svg = document.getElementById("svgThreadsChart");
    if (!svg) return;
    svg.replaceChildren();
    svg.appendChild(svgEl("rect", { x: 0, y: 0, width: 640, height: 380, rx: 12, fill: "#0e1118" }));

    // Take latest batch of up to 4 worker levels (1, 5, 10, 20)
    let series = [];
    if (metrics && metrics.length > 0) {
      const latestBatchId = metrics[0].batchId;
      series = metrics
        .filter(m => m.batchId === latestBatchId)
        .sort((a, b) => a.workerCount - b.workerCount);
    }

    if (series.length === 0) {
      svg.appendChild(svgEl("text", {
        x: 320, y: 190, fill: "#9ba1b0", "font-size": 14, "text-anchor": "middle"
      }, "Click 'Run 4-Thread Benchmark' to plot 1 / 5 / 10 / 20 thread TPS & latency."));
      return;
    }

    const padL = 68;
    const padR = 68;
    const padT = 44;
    const padB = 64;
    const plotW = 640 - padL - padR;
    const plotH = 380 - padT - padB;

    const maxTps = Math.max(10, ...series.map(d => Number(d.tps || 0))) * 1.15;
    const maxMs = Math.max(10, ...series.map(d => Number(d.elapsedMs || 0))) * 1.15;

    // Grid lines
    for (let g = 0; g <= 4; g++) {
      const y = padT + (plotH * g) / 4;
      svg.appendChild(svgEl("line", {
        x1: padL, y1: y, x2: 640 - padR, y2: y,
        stroke: "rgba(255,255,255,0.08)", "stroke-width": 1
      }));
      const tpsLabel = Math.round(maxTps * (1 - g / 4));
      svg.appendChild(svgEl("text", {
        x: padL - 10, y: y + 4, fill: "#fb923c", "font-size": 10.5, "text-anchor": "end"
      }, `${tpsLabel}`));
      const msLabel = Math.round(maxMs * (1 - g / 4));
      svg.appendChild(svgEl("text", {
        x: 640 - padR + 10, y: y + 4, fill: "#60a5fa", "font-size": 10.5, "text-anchor": "start"
      }, `${msLabel}ms`));
    }

    const stepX = plotW / series.length;
    const linePoints = [];

    series.forEach((d, idx) => {
      const centerX = padL + stepX * idx + stepX / 2;
      const barW = Math.min(48, stepX * 0.42);
      const msH = (Number(d.elapsedMs || 0) / maxMs) * plotH;
      const barY = padT + plotH - msH;

      svg.appendChild(svgEl("rect", {
        x: centerX - barW / 2, y: barY, width: barW, height: Math.max(2, msH),
        rx: 6, fill: "rgba(59,130,246,0.45)", stroke: "#60a5fa", "stroke-width": 1.2
      }));

      const tpsY = padT + plotH - (Number(d.tps || 0) / maxTps) * plotH;
      linePoints.push(`${centerX.toFixed(1)},${tpsY.toFixed(1)}`);

      svg.appendChild(svgEl("text", {
        x: centerX, y: padT + plotH + 22, fill: "#e8eaef", "font-size": 12, "font-weight": 600, "text-anchor": "middle"
      }, `${d.workerCount} Thread${d.workerCount === 1 ? "" : "s"}`));
      svg.appendChild(svgEl("text", {
        x: centerX, y: padT + plotH + 38, fill: "#9ba1b0", "font-size": 10, "text-anchor": "middle"
      }, `${d.elapsedMs} ms`));
    });

    svg.appendChild(svgEl("polyline", {
      points: linePoints.join(" "),
      fill: "none", stroke: "#f97316", "stroke-width": 3, "stroke-linejoin": "round"
    }));

    series.forEach((d, idx) => {
      const [px, py] = linePoints[idx].split(",");
      svg.appendChild(svgEl("circle", {
        cx: px, cy: py, r: 5, fill: "#f97316", stroke: "#fff", "stroke-width": 1.5
      }));
      svg.appendChild(svgEl("text", {
        x: px, y: Number(py) - 10, fill: "#fdba74", "font-size": 11, "font-weight": 700, "text-anchor": "middle"
      }, `${Math.round(d.tps)} tx/s`));
    });

    // Legend
    svg.appendChild(svgEl("circle", { cx: 88, cy: 20, r: 5, fill: "#f97316" }));
    svg.appendChild(svgEl("text", { x: 98, y: 24, fill: "#fdba74", "font-size": 11 }, "Throughput (tx/s)"));
    svg.appendChild(svgEl("rect", { x: 240, y: 15, width: 12, height: 10, rx: 2, fill: "rgba(59,130,246,0.6)" }));
    svg.appendChild(svgEl("text", { x: 258, y: 24, fill: "#93c5fd", "font-size": 11 }, "Elapsed Time (ms)"));
  }

  function renderBranchVolumeSvg(branches) {
    const svg = document.getElementById("svgBranchVolumeChart");
    if (!svg) return;
    svg.replaceChildren();
    svg.appendChild(svgEl("rect", { x: 0, y: 0, width: 900, height: 280, rx: 12, fill: "#0e1118" }));

    if (!branches || branches.length === 0) {
      svg.appendChild(svgEl("text", {
        x: 450, y: 140, fill: "#9ba1b0", "font-size": 14, "text-anchor": "middle"
      }, "No branch metrics loaded yet."));
      return;
    }

    const padL = 70;
    const padR = 40;
    const padT = 36;
    const padB = 56;
    const plotW = 900 - padL - padR;
    const plotH = 280 - padT - padB;
    const maxTx = Math.max(10, ...branches.map(b => Number(b.transactionCount || 0))) * 1.15;
    const maxBal = Math.max(1000, ...branches.map(b => Number(b.totalBalance || 0))) * 1.15;

    for (let g = 0; g <= 3; g++) {
      const y = padT + (plotH * g) / 3;
      svg.appendChild(svgEl("line", {
        x1: padL, y1: y, x2: 900 - padR, y2: y,
        stroke: "rgba(255,255,255,0.08)", "stroke-width": 1
      }));
    }

    const groupW = plotW / branches.length;
    branches.forEach((b, idx) => {
      const baseX = padL + idx * groupW + groupW / 2;
      const barW = 34;

      const txH = (Number(b.transactionCount || 0) / maxTx) * plotH;
      const balH = (Number(b.totalBalance || 0) / maxBal) * plotH;

      svg.appendChild(svgEl("rect", {
        x: baseX - barW - 4, y: padT + plotH - txH, width: barW, height: Math.max(3, txH),
        rx: 5, fill: "#f97316"
      }));
      svg.appendChild(svgEl("text", {
        x: baseX - barW / 2 - 4, y: padT + plotH - txH - 6,
        fill: "#fdba74", "font-size": 10.5, "text-anchor": "middle"
      }, `${b.transactionCount} tx`));

      svg.appendChild(svgEl("rect", {
        x: baseX + 4, y: padT + plotH - balH, width: barW, height: Math.max(3, balH),
        rx: 5, fill: "#22c55e"
      }));
      svg.appendChild(svgEl("text", {
        x: baseX + barW / 2 + 4, y: padT + plotH - balH - 6,
        fill: "#86efac", "font-size": 10.5, "text-anchor": "middle"
      }, formatCompactINR(b.totalBalance)));

      svg.appendChild(svgEl("text", {
        x: baseX, y: padT + plotH + 20, fill: "#fff", "font-size": 12, "font-weight": 700, "text-anchor": "middle"
      }, `${b.branchId} (${b.code})`));
      svg.appendChild(svgEl("text", {
        x: baseX, y: padT + plotH + 36, fill: "#9ba1b0", "font-size": 10.5, "text-anchor": "middle"
      }, `${b.city} · ${b.customerAccounts} customers`));
    });

    svg.appendChild(svgEl("rect", { x: 74, y: 12, width: 12, height: 10, rx: 2, fill: "#f97316" }));
    svg.appendChild(svgEl("text", { x: 92, y: 21, fill: "#fdba74", "font-size": 11 }, "Transaction Volume"));
    svg.appendChild(svgEl("rect", { x: 230, y: 12, width: 12, height: 10, rx: 2, fill: "#22c55e" }));
    svg.appendChild(svgEl("text", { x: 248, y: 21, fill: "#86efac", "font-size": 11 }, "Branch Liquidity (INR)"));
  }

  function renderBenchMetricsTable(threadMetrics, coordinationMetrics) {
    const body = document.getElementById("benchMetricsBody");
    if (!body) return;
    const rows = [...(threadMetrics || []), ...(coordinationMetrics || [])]
      .sort((a, b) => new Date(b.createdAt) - new Date(a.createdAt))
      .slice(0, 20);
    body.replaceChildren(...rows.map(m => {
      const row = document.createElement("tr");
      addCell(row, m.simulationType);
      addCell(row, m.workerCount);
      addCell(row, m.transactionCount);
      addCell(row, m.successCount);
      addCell(row, m.rejectedCount);
      addCell(row, `${m.elapsedMs} ms`);
      addCell(row, `${m.tps}`);
      addCell(row, `${m.avgDurationMs}`);
      return row;
    }));
  }

  async function refreshCoordination() {
    if (!permissions.viewCoordination) return;
    const data = await window.BMB_API.coordinationOverview();
    setText("coordCustomers", data.activeCustomers);
    setText("coordBranches", data.branches.length);
    setText("coordIt", data.staff.filter(s => s.role === "IT").length);
    setText("coordManager", data.staff.filter(s => s.role === "MANAGER").length);
    renderBranchTopologySvg(data.branches, data.staff);
    renderThreadsChartSvg(data.threadBenchmarks);
    renderBranchVolumeSvg(data.branches);
    renderBenchMetricsTable(data.threadBenchmarks, data.coordinationRuns);
  }

  async function runSecurityChecks() {
    if (!permissions.viewSecurity) return;
    const report = await window.BMB_API.runSecurityChecks();
    const grid = document.getElementById("securityChecksGrid");
    grid.replaceChildren(...report.checks.map(chk => {
      const card = document.createElement("div");
      card.className = "test-card";
      const header = document.createElement("div");
      header.className = "test-header";
      const title = document.createElement("strong");
      title.textContent = `${chk.code} · ${chk.name}`;
      const badge = document.createElement("span");
      badge.className = `status-badge ${chk.status === "PASS" ? "success" : "failed"}`;
      badge.textContent = chk.status;
      header.append(title, badge);
      const desc = document.createElement("p");
      desc.style.cssText = "font-size:13px;color:var(--text-muted);margin-top:8px";
      desc.textContent = chk.details;
      card.append(header, desc);
      return card;
    }));
    await refreshSecurityLogs();
    toast(`Security check suite ${report.status}: ${report.passed}/${report.passed + report.failed} passed`,
      report.status === "PASSED" ? "success" : "error");
  }

  async function refreshSecurityLogs() {
    if (!permissions.viewSecurity) return;
    const [failures, events, trail] = await Promise.all([
      window.BMB_API.auditFailures(40),
      window.BMB_API.securityEvents(40),
      window.BMB_API.auditTrail(40)
    ]);
    document.getElementById("failedTxBody").replaceChildren(...failures.map(f => {
      const row = document.createElement("tr");
      addCell(row, f.transactionId, "transaction-id");
      badgeCell(row, f.errorCategory, "rejected");
      addCell(row, f.reason);
      addCell(row, f.accountId || "—");
      addCell(row, formatTime(f.createdAt));
      return row;
    }));
    document.getElementById("securityEventsBody").replaceChildren(...events.map(ev => {
      const row = document.createElement("tr");
      addCell(row, ev.eventType);
      addCell(row, ev.actorId);
      badgeCell(row, ev.outcome, ev.outcome === "ALLOWED" || ev.outcome === "PASSED" ? "success" : "rejected");
      addCell(row, ev.details);
      addCell(row, formatTime(ev.createdAt));
      return row;
    }));
    document.getElementById("auditTrailBody").replaceChildren(...trail.map(a => {
      const row = document.createElement("tr");
      addCell(row, a.transactionId, "transaction-id");
      addCell(row, a.eventType);
      badgeCell(row, a.outcome, String(a.outcome).toLowerCase());
      addCell(row, a.workerName);
      addCell(row, `${a.durationMs} ms`);
      addCell(row, a.reason || "—");
      addCell(row, formatTime(a.createdAt));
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
      await refreshTestRuns();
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

  async function refreshTestRuns() {
    const history = document.getElementById("testRunHistory");
    const runs = await window.BMB_API.testRuns(100);
    if (runs.length === 0) {
      history.textContent = "No simulation runs have been saved.";
      return;
    }
    history.replaceChildren(...runs.map(run => {
      const row = document.createElement("div");
      const result = document.createElement("span");
      row.style.cssText = "padding:8px 0;border-bottom:1px solid var(--border)";
      result.className = `status-badge ${run.status === "PASSED" ? "success" : "failed"}`;
      result.textContent = run.status;
      row.append(
        document.createTextNode(
          `${formatTime(run.createdAt)} · ${run.id} · ${run.durationMs} ms · ${run.message} · `
        ),
        result
      );
      return row;
    }));
  }

  async function runAllTests() {
    const button = document.getElementById("runAllTestsBtn");
    button.disabled = true;
    button.textContent = "Running suite…";
    try {
      const outcome = await window.BMB_API.runAllTests();
      toast(`Run All: ${outcome.passed} passed, ${outcome.failed} failed`, outcome.failed === 0 ? "success" : "error");
      await refreshTestRuns();
      await refreshOverview();
    } catch (error) {
      toast(error.message, "error");
    } finally {
      button.disabled = false;
      button.textContent = "Run All Tests";
    }
  }

  function renderTests() {
    const list = document.getElementById("testList");
    list.replaceChildren(...window.BMB_SEED.testCases.map(testCase => {
      const card = document.createElement("div");
      const header = document.createElement("div");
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

  document.getElementById("runAllTestsBtn").addEventListener("click", runAllTests);

  const runThreadsBenchBtn = document.getElementById("runThreadsBenchBtn");
  if (runThreadsBenchBtn) {
    runThreadsBenchBtn.addEventListener("click", async () => {
      const txPerLevel = Number(document.getElementById("benchTxSelect").value);
      runThreadsBenchBtn.disabled = true;
      runThreadsBenchBtn.textContent = "Benchmarking 1/5/10/20…";
      try {
        const report = await window.BMB_API.runThreadsBenchmark(txPerLevel);
        setText("coordSimSummary",
          `4-Thread Benchmark complete (${report.transactionsPerLevel} tx/level): security checks ${report.securityReport.status}.`);
        toast("4-thread benchmark completed", "success");
        await refreshCoordination();
      } catch (error) {
        toast(error.message, "error");
      } finally {
        runThreadsBenchBtn.disabled = false;
        runThreadsBenchBtn.textContent = "Run 4-Thread Benchmark";
      }
    });
  }

  const runBranchCoordBtn = document.getElementById("runBranchCoordBtn");
  if (runBranchCoordBtn) {
    runBranchCoordBtn.addEventListener("click", async () => {
      const workers = Number(document.getElementById("coordWorkersSelect").value);
      const transactions = Number(document.getElementById("coordTxSelect").value);
      runBranchCoordBtn.disabled = true;
      runBranchCoordBtn.textContent = "Coordinating 5 Branches…";
      try {
        const report = await window.BMB_API.runBranchCoordination(workers, transactions);
        setText("coordSimSummary",
          `Simulated ${report.customersSimulated} customers across ${report.branchesCount} branches (${report.itNodes} IT, ${report.managers} Manager) on ${report.metric.workerCount} threads: ${report.metric.successCount} succeeded, ${report.metric.rejectedCount} rejected, ${report.metric.tps} tx/s, balance conserved=${report.balanceConserved}.`);
        toast("5-branch coordination simulation completed", "success");
        await Promise.all([refreshCoordination(), refreshOverview()]);
      } catch (error) {
        toast(error.message, "error");
      } finally {
        runBranchCoordBtn.disabled = false;
        runBranchCoordBtn.textContent = "Run 5-Branch Simulation";
      }
    });
  }

  const runSecurityChecksBtn = document.getElementById("runSecurityChecksBtn");
  if (runSecurityChecksBtn) {
    runSecurityChecksBtn.addEventListener("click", () => {
      runSecurityChecks().catch(error => toast(error.message, "error"));
    });
  }

  const accountBranchFilter = document.getElementById("accountBranchFilter");
  if (accountBranchFilter) {
    accountBranchFilter.addEventListener("change", () => {
      refreshAccounts().catch(error => toast(error.message, "error"));
    });
  }

  async function renderApprovals() {
    const list = document.getElementById("approvalList");
    const profiles = await window.BMB_API.pendingProfiles("ALL");
    if (profiles.length === 0) {
      list.textContent = "No customer ID requests have been submitted.";
      return;
    }
    list.replaceChildren(...profiles.map(profile => {
      const card = document.createElement("div");
      const details = document.createElement("div");
      const actions = document.createElement("div");
      const name = document.createElement("strong");
      const meta = document.createElement("span");
      const status = document.createElement("span");
      card.className = "panel";
      card.style.marginBottom = "12px";
      name.textContent = profile.name;
      details.append(name, document.createTextNode(` · ${profile.email}`));
      meta.textContent = `Request: ${profile.requestId} · Branch: ${profile.branchName} · Submitted: ${formatTime(profile.createdAt)}`;
      meta.style.cssText = "display:block;font-size:13px;color:var(--text-muted)";
      details.appendChild(meta);
      status.className = `status-badge ${String(profile.status).toLowerCase()}`;
      status.textContent = profile.status;
      details.appendChild(status);
      actions.style.display = "flex";
      actions.style.gap = "8px";
      if (profile.status === "PENDING") ["APPROVE", "REJECT"].forEach(decision => {
        const button = document.createElement("button");
        button.className = decision === "APPROVE" ? "btn btn-primary btn-sm" : "btn btn-ghost btn-sm";
        button.textContent = decision === "APPROVE" ? "Approve" : "Reject";
        button.addEventListener("click", async () => {
          button.disabled = true;
          try {
            const result = await window.BMB_API.decideProfile(profile.requestId, decision);
            const message = result.temporaryPassword
              ? `Approved. New customer ID: ${result.userId}; account: ${result.accountId}; temporary password: ${result.temporaryPassword}`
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
      card.append(details);
      if (profile.status === "PENDING") card.appendChild(actions);
      return card;
    }));
  }

  const viewTitles = {
    overview: "Transaction Engine Overview",
    coordination: "5-Branch Coordination & Performance",
    security: "Banking Security Checks & Audit Trail",
    channels: "Channel Access",
    tests: "Transaction Test Simulator",
    approvals: "Customer ID Approvals",
    accounts: "Customer Accounts",
    accountRequests: "Account Control Requests",
    profile: "Profile",
    transactions: "Transaction History",
    demo: "Local Demo Simulator"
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
    if (name === "coordination") refreshCoordination().catch(error => toast(error.message, "error"));
    if (name === "security") runSecurityChecks().catch(error => toast(error.message, "error"));
    if (name === "channels") renderChannels();
    if (name === "tests") {
      renderTests();
      refreshTestRuns().catch(error => toast(error.message, "error"));
    }
    if (name === "approvals") renderApprovals().catch(error => toast(error.message, "error"));
    if (name === "accounts") refreshAccounts().catch(error => toast(error.message, "error"));
    if (name === "accountRequests") refreshAccountRequests().catch(error => toast(error.message, "error"));
    if (name === "profile") refreshProfile().catch(error => toast(error.message, "error"));
    if (name === "transactions") refreshTransactions().catch(error => toast(error.message, "error"));
  }

  document.querySelectorAll(".nav-item[data-view]").forEach(item => {
    item.addEventListener("click", () => showView(item.dataset.view));
  });
  if (sessionStorage.getItem("bmb_dashboard_demo_autostart") === "true") {
    sessionStorage.removeItem("bmb_dashboard_demo_autostart");
    showView("demo");
    startDemoSimulation();
  }
  document.getElementById("transactionSearchForm").addEventListener("submit", event => {
    event.preventDefault();
    refreshTransactions().catch(error => toast(error.message, "error"));
  });
  document.getElementById("transactionSearchForm").addEventListener("reset", () => {
    setTimeout(() => refreshTransactions().catch(error => toast(error.message, "error")), 0);
  });
  document.getElementById("signOutBtn").addEventListener("click", async () => {
    try {
      await window.BMB_AUTH.logout();
    } catch (error) {
      toast(error.message, "error");
      window.BMB_AUTH.clear();
    } finally {
      window.location.replace("index.html");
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
    "Transactions run via bounded ExecutorService pools (1 / 5 / 10 / 20 workers) across 5 coordinated branches (BR01–BR05) with deterministic row locking.";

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
    const selectedChannel = document.getElementById("txChannel")
      ? document.getElementById("txChannel").value
      : (session.role === "CUSTOMER" ? "INTERNET" : "BRANCH");
    const transaction = {
      transactionId,
      type,
      sourceAccountId: type === "DEPOSIT" ? null : document.getElementById("sourceAccount").value.trim(),
      destinationAccountId: type === "WITHDRAWAL" ? null : document.getElementById("destAccount").value.trim(),
      amount: Number(document.getElementById("amount").value),
      channel: selectedChannel
    };
    submitButton.disabled = true;
    try {
      sessionStorage.setItem("bmb_pending_transaction", JSON.stringify(transaction));
      window.location.assign("payment.html");
    } catch (error) {
      toast(error.message, "error");
    } finally {
      submitButton.disabled = false;
    }
  });

  renderChannels();
  if (session.role === "CUSTOMER") {
    refreshAccounts().catch(error => toast(error.message, "error"));
    setText("pageTitle", "Customer Banking Overview");
  } else if (session.role === "IT") {
    setText("pageTitle", "IT Security & Audit Console");
  }
  window.BMB_AUTH.enforceHomeOnHistory();
  refreshOverview();
  setInterval(() => {
    if (document.visibilityState === "visible") refreshOverview();
  }, 10000);
})();
