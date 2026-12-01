/**
 * BMB Dashboard – role-aware, channels, test simulator, approvals
 */
(function () {
  if (!window.BMB_AUTH.requireAuth("index.html")) return;

  const session = window.BMB_AUTH.getSession();
  const perms = window.BMB_SEED.permissions[session.role];

  document.getElementById("userName").textContent = session.name;
  document.getElementById("userRole").textContent = session.role.replace("_", " ");
  document.getElementById("userAvatar").textContent = session.name.split(" ").map(n => n[0]).join("").slice(0, 2);

  if (perms.runTests) document.getElementById("navTests").style.display = "flex";
  if (perms.approveProfiles) document.getElementById("navApprovals").style.display = "flex";

  document.getElementById("signOutBtn").addEventListener("click", () => {
    window.BMB_AUTH.logout();
    window.location.href = "index.html";
  });

  function updateClock() {
    document.getElementById("clock").textContent = new Date().toLocaleString("en-IN", {
      weekday: "short", day: "numeric", month: "short",
      hour: "2-digit", minute: "2-digit", second: "2-digit"
    });
  }
  setInterval(updateClock, 1000);
  updateClock();

  function toast(msg, type = "info") {
    const c = document.getElementById("toastContainer");
    const el = document.createElement("div");
    el.className = "toast " + type;
    el.innerHTML = "<span>" + (type === "success" ? "✓" : type === "error" ? "✕" : "ℹ") + "</span><span>" + msg + "</span>";
    c.appendChild(el);
    setTimeout(() => { el.style.opacity = "0"; setTimeout(() => el.remove(), 300); }, 3500);
  }

  const views = ["overview", "channels", "tests", "approvals", "accounts", "transactions"];
  function showView(name) {
    views.forEach(v => {
      const el = document.getElementById("view-" + v);
      if (el) el.style.display = v === name ? "block" : "none";
    });
    document.querySelectorAll(".nav-item[data-view]").forEach(n => {
      n.classList.toggle("active", n.dataset.view === name);
    });
    const titles = {
      overview: "Transaction Engine Overview",
      channels: "Channel Access",
      tests: "Investigator Test Simulator",
      approvals: "Profile Approvals",
      accounts: "Customer Accounts",
      transactions: "All Transactions"
    };
    document.getElementById("pageTitle").textContent = titles[name] || name;
    if (name === "channels") renderChannels();
    if (name === "tests") renderTests();
    if (name === "approvals") renderApprovals();
    if (name === "accounts") renderCustomers();
  }

  document.querySelectorAll(".nav-item[data-view]").forEach(item => {
    item.addEventListener("click", () => showView(item.dataset.view));
  });

  function renderChannels() {
    const grid = document.getElementById("channelGrid");
    const channels = perms.channels || [];
    const icons = { ATM: "🏧", INTERNET: "🌐", MOBILE: "📱", BRANCH: "🏦", ALL: "⚡" };
    const descs = {
      ATM: "Cash withdrawal, balance enquiry, mini-statement",
      INTERNET: "Full internet banking – transfers, deposits, statements",
      MOBILE: "Mobile app channel – same operations as internet banking",
      BRANCH: "Counter operations and teller transactions",
      ALL: "Unrestricted access to every channel"
    };
    grid.innerHTML = channels.map(ch =>
      '<div class="feature-card">' +
      '<div class="feature-icon" style="background:rgba(249,115,22,0.15);color:var(--primary);font-size:24px">' + (icons[ch] || "•") + '</div>' +
      '<h3>' + ch + '</h3><p>' + (descs[ch] || "") + '</p>' +
      '<button class="btn btn-outline btn-sm" style="margin-top:12px">Open ' + ch + '</button></div>'
    ).join("");
  }

  function renderTests() {
    const list = document.getElementById("testList");
    list.innerHTML = window.BMB_SEED.testCases.map(tc =>
      '<div class="test-card" id="tc-' + tc.id + '">' +
      '<div class="test-header"><div><strong>' + tc.id + '</strong> · ' + tc.name +
      ' <span class="status-badge" style="margin-left:8px;background:rgba(139,92,246,0.15);color:var(--accent-2)">' + tc.category + '</span></div>' +
      '<button class="btn btn-primary btn-sm run-test-btn" data-id="' + tc.id + '">Run Test</button></div>' +
      '<p style="font-size:13px;color:var(--text-muted);margin-top:8px">' + tc.desc + '</p>' +
      '<div class="test-result" id="result-' + tc.id + '" style="display:none;margin-top:10px;font-size:13px"></div></div>'
    ).join("");

    list.querySelectorAll(".run-test-btn").forEach(btn => {
      btn.addEventListener("click", () => runTest(btn.dataset.id, btn));
    });
  }

  function logTest(msg) {
    const log = document.getElementById("testLog");
    const line = document.createElement("div");
    line.textContent = "[" + new Date().toLocaleTimeString() + "] " + msg;
    log.prepend(line);
  }

  function runTest(id, btn) {
    const tc = window.BMB_SEED.testCases.find(t => t.id === id);
    if (!tc) return;
    btn.disabled = true;
    btn.textContent = "Running…";
    logTest("Starting " + id + ": " + tc.name);
    setTimeout(() => {
      const passed = Math.random() > 0.08;
      const resultEl = document.getElementById("result-" + id);
      resultEl.style.display = "block";
      if (passed) {
        resultEl.innerHTML = '<span style="color:var(--success)">✓ PASSED</span> — Invariant held.';
        logTest(id + " PASSED");
        toast(id + " passed", "success");
      } else {
        resultEl.innerHTML = '<span style="color:var(--danger)">✕ FAILED</span> — Review logs.';
        logTest(id + " FAILED");
        toast(id + " failed", "error");
      }
      btn.disabled = false;
      btn.textContent = "Run Again";
    }, 1200 + Math.random() * 800);
  }

  function renderApprovals() {
    const list = document.getElementById("approvalList");
    const pending = window.BMB_SEED.getPendingProfiles().filter(p => p.status === "PENDING");
    if (pending.length === 0) {
      list.innerHTML = '<p style="color:var(--text-muted)">No pending profile requests.</p>';
      return;
    }
    list.innerHTML = pending.map(p => {
      const branch = window.BMB_SEED.getBranch(p.branchId);
      return '<div class="panel" style="margin-bottom:12px"><div style="display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:12px">' +
        '<div><strong>' + p.name + '</strong> · ' + p.email + '<br><span style="font-size:13px;color:var(--text-muted)">Role: ' + p.requestedRole + ' · Branch: ' + (branch ? branch.name : p.branchId) + '</span></div>' +
        '<div style="display:flex;gap:8px">' +
        '<button class="btn btn-primary btn-sm approve-btn" data-id="' + p.id + '">Approve</button>' +
        '<button class="btn btn-ghost btn-sm reject-btn" data-id="' + p.id + '">Reject</button></div></div></div>';
    }).join("");

    list.querySelectorAll(".approve-btn").forEach(b => {
      b.addEventListener("click", () => {
        window.BMB_SEED.approveProfile(b.dataset.id);
        toast("Profile approved.", "success");
        renderApprovals();
      });
    });
    list.querySelectorAll(".reject-btn").forEach(b => {
      b.addEventListener("click", () => {
        window.BMB_SEED.rejectProfile(b.dataset.id);
        toast("Profile rejected.", "info");
        renderApprovals();
      });
    });
  }

  function renderCustomers() {
    const body = document.getElementById("custTableBody");
    body.innerHTML = window.BMB_SEED.customers.slice(0, 20).map(c => {
      const br = window.BMB_SEED.getBranch(c.branchId);
      return '<tr><td>' + c.id + '</td><td>' + c.name + '</td><td>' + c.accountId + '</td><td>' + (br ? br.code : c.branchId) +
        '</td><td>₹' + c.balance.toLocaleString("en-IN") + '</td><td><span class="status-badge ' + (c.status === "ACTIVE" ? "success" : "failed") + '">' + c.status + '</span></td></tr>';
    }).join("");
  }

  // Live simulation
  const accounts = ["ACC1001", "ACC1002", "ACC2004", "ACC3001", "ACC4500"];
  const types = ["DEPOSIT", "WITHDRAWAL", "TRANSFER"];
  let total = 12847, success = 12104, failed = 743, tps = 186;

  function formatINR(n) {
    return "₹" + Number(n).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  }
  function timeAgo(ts) {
    const s = Math.floor((Date.now() - ts) / 1000);
    if (s < 5) return "just now";
    if (s < 60) return s + "s ago";
    return Math.floor(s / 60) + "m ago";
  }
  function randomTxn() {
    const type = types[Math.floor(Math.random() * types.length)];
    const status = Math.random() > 0.12 ? "success" : (Math.random() > 0.5 ? "failed" : "rejected");
    const amount = Math.floor(Math.random() * 45000) + 500;
    const src = accounts[Math.floor(Math.random() * accounts.length)];
    let dest = accounts[Math.floor(Math.random() * accounts.length)];
    while (dest === src) dest = accounts[Math.floor(Math.random() * accounts.length)];
    return { id: "TXN" + (100000 + Math.floor(Math.random() * 900000)), type, status, amount, src, dest, ts: Date.now() };
  }

  const tableBody = document.getElementById("txTableBody");
  const feed = document.getElementById("liveFeed");

  function addToTable(txn) {
    const tr = document.createElement("tr");
    const acc = txn.type === "TRANSFER" ? txn.src + " → " + txn.dest : txn.src;
    tr.innerHTML = '<td style="font-family:monospace;font-size:12px">' + txn.id + '</td><td>' + txn.type + '</td><td>' + acc +
      '</td><td style="font-weight:600">' + formatINR(txn.amount) + '</td><td><span class="status-badge ' + txn.status + '">' + txn.status +
      '</span></td><td style="color:var(--text-dim)">' + timeAgo(txn.ts) + '</td>';
    tableBody.prepend(tr);
    while (tableBody.children.length > 12) tableBody.lastChild.remove();
  }
  function addToFeed(txn) {
    const icon = txn.status === "success" ? "✓" : txn.status === "failed" ? "✕" : "!";
    const item = document.createElement("div");
    item.className = "feed-item";
    item.innerHTML = '<div class="feed-icon ' + txn.status + '">' + icon + '</div><div class="feed-content"><div class="feed-title">' +
      txn.type + " • " + txn.id + '</div><div class="feed-meta">' + txn.src + (txn.type === "TRANSFER" ? " → " + txn.dest : "") +
      " • " + timeAgo(txn.ts) + '</div></div><div class="feed-amount">' + formatINR(txn.amount) + '</div>';
    feed.prepend(item);
    while (feed.children.length > 15) feed.lastChild.remove();
  }

  for (let i = 0; i < 8; i++) {
    const t = randomTxn();
    t.ts = Date.now() - (i * 12000);
    addToTable(t);
    addToFeed(t);
  }

  function tick() {
    const txn = randomTxn();
    addToTable(txn);
    addToFeed(txn);
    total++;
    if (txn.status === "success") success++; else failed++;
    tps = 160 + Math.floor(Math.random() * 50);
    document.getElementById("metricTotal").textContent = total.toLocaleString();
    document.getElementById("metricSuccess").textContent = success.toLocaleString();
    document.getElementById("metricFailed").textContent = failed.toLocaleString();
    document.getElementById("metricTps").textContent = tps;
  }
  setInterval(tick, 2800 + Math.random() * 1500);

  const workerBox = document.getElementById("workerStatus");
  function renderWorkers() {
    workerBox.innerHTML = "";
    for (let i = 1; i <= 10; i++) {
      const busy = Math.random() > 0.35;
      const el = document.createElement("div");
      el.style.cssText = "padding:10px 16px;border-radius:8px;font-size:12px;font-weight:500;background:" +
        (busy ? "rgba(34,197,94,0.12)" : "rgba(255,255,255,0.04)") + ";border:1px solid " +
        (busy ? "rgba(34,197,94,0.3)" : "var(--border)") + ";color:" + (busy ? "var(--success)" : "var(--text-dim)");
      el.textContent = "W" + i + (busy ? " • processing" : " • idle");
      workerBox.appendChild(el);
    }
  }
  renderWorkers();
  setInterval(renderWorkers, 4000);

  // Modal
  const modal = document.getElementById("txModal");
  const form = document.getElementById("txForm");
  const txType = document.getElementById("txType");

  function openModal(type) {
    type = type || "TRANSFER";
    txType.value = type;
    document.getElementById("modalTitle").textContent = type === "DEPOSIT" ? "New Deposit" : type === "WITHDRAWAL" ? "New Withdrawal" : "New Transfer";
    document.getElementById("sourceGroup").style.display = type === "DEPOSIT" ? "none" : "block";
    document.getElementById("destGroup").style.display = type === "WITHDRAWAL" ? "none" : "block";
    modal.classList.add("open");
  }
  function closeModal() { modal.classList.remove("open"); }

  document.getElementById("openTransferBtn").addEventListener("click", () => openModal("TRANSFER"));
  document.getElementById("closeModal").addEventListener("click", closeModal);
  document.getElementById("cancelModal").addEventListener("click", closeModal);
  modal.addEventListener("click", e => { if (e.target === modal) closeModal(); });
  document.querySelectorAll(".action-btn").forEach(btn => {
    btn.addEventListener("click", () => openModal(btn.dataset.action.toUpperCase()));
  });

  form.addEventListener("submit", e => {
    e.preventDefault();
    const type = txType.value;
    const amount = parseFloat(document.getElementById("amount").value);
    const src = document.getElementById("sourceAccount").value || "ACC1001";
    const dest = document.getElementById("destAccount").value || "ACC2004";
    let id = document.getElementById("txnId").value.trim() || ("TXN" + Date.now().toString().slice(-8));
    const submitBtn = form.querySelector('[type="submit"]');
    submitBtn.disabled = true;
    submitBtn.textContent = "Processing…";
    setTimeout(() => {
      const status = Math.random() > 0.15 ? "success" : "rejected";
      const txn = { id: id, type: type, status: status, amount: amount, src: src, dest: dest, ts: Date.now() };
      addToTable(txn);
      addToFeed(txn);
      total++;
      if (status === "success") { success++; toast(type + " of " + formatINR(amount) + " completed", "success"); }
      else { failed++; toast(type + " rejected", "error"); }
      document.getElementById("metricTotal").textContent = total.toLocaleString();
      document.getElementById("metricSuccess").textContent = success.toLocaleString();
      document.getElementById("metricFailed").textContent = failed.toLocaleString();
      submitBtn.disabled = false;
      submitBtn.textContent = "Execute Securely";
      closeModal();
    }, 1100);
  });

  const sideOrb = document.getElementById("sideOrb");
  if (sideOrb) {
    const ctx = sideOrb.getContext("2d");
    let t = 0;
    (function draw() {
      t += 0.05;
      ctx.clearRect(0, 0, 32, 32);
      const g = ctx.createRadialGradient(16, 16, 1, 16, 16, 14);
      g.addColorStop(0, "hsl(" + (25 + Math.sin(t) * 12) + ", 95%, 60%)");
      g.addColorStop(0.6, "hsl(270, 70%, 50%)");
      g.addColorStop(1, "transparent");
      ctx.fillStyle = g;
      ctx.beginPath();
      ctx.arc(16, 16, 14, 0, Math.PI * 2);
      ctx.fill();
      requestAnimationFrame(draw);
    })();
  }
})();
