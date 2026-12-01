/**
 * Landing page – Sign-in popup, role selection, new profile
 */
(function () {
  const modal = document.getElementById("signInModal");
  const stepRole = document.getElementById("stepRole");
  const stepCreds = document.getElementById("stepCreds");
  const stepNew = document.getElementById("stepNewProfile");
  const title = document.getElementById("signinTitle");
  let selectedRole = null;

  function toast(msg, type = "info") {
    const c = document.getElementById("toastContainer");
    const el = document.createElement("div");
    el.className = `toast ${type}`;
    el.innerHTML = `<span>${type === "success" ? "✓" : type === "error" ? "✕" : "ℹ"}</span><span>${msg}</span>`;
    c.appendChild(el);
    setTimeout(() => { el.style.opacity = "0"; setTimeout(() => el.remove(), 300); }, 3500);
  }

  function openModal() {
    modal.classList.add("open");
    showStep("role");
  }
  function closeModal() {
    modal.classList.remove("open");
  }

  function showStep(name) {
    stepRole.style.display = name === "role" ? "block" : "none";
    stepCreds.style.display = name === "creds" ? "block" : "none";
    stepNew.style.display = name === "new" ? "block" : "none";
    if (name === "role") title.textContent = "Who are you?";
    if (name === "creds") title.textContent = "Sign In";
    if (name === "new") title.textContent = "Request New Profile";
  }

  // Open buttons
  ["openSignInBtn", "openSignInBtn2", "openSignInBtn3"].forEach(id => {
    const el = document.getElementById(id);
    if (el) el.addEventListener("click", openModal);
  });
  document.getElementById("closeSignIn").addEventListener("click", closeModal);
  modal.addEventListener("click", e => { if (e.target === modal) closeModal(); });

  // Role cards
  document.querySelectorAll(".role-card").forEach(card => {
    card.addEventListener("click", () => {
      selectedRole = card.dataset.role;
      const demos = {
        LEADER: window.BMB_SEED.leaders,
        ADMIN_HEAD: window.BMB_SEED.adminHeads,
        MANAGER: window.BMB_SEED.managers,
        CUSTOMER: window.BMB_SEED.customers.slice(0, 3)
      };
      const list = demos[selectedRole] || [];
      const hint = list.map(u => `${u.id} / ${u.email} → ${u.password}`).join("<br>");
      document.getElementById("roleHint").textContent = `Signing in as ${selectedRole.replace("_", " ")}`;
      document.getElementById("demoHint").innerHTML = `<strong>Demo accounts:</strong><br>${hint}`;
      if (list[0]) {
        document.getElementById("loginId").value = list[0].email;
        document.getElementById("loginPass").value = list[0].password;
      }
      showStep("creds");
    });
  });

  document.getElementById("backToRole").addEventListener("click", () => showStep("role"));
  document.getElementById("goNewProfile").addEventListener("click", () => {
    // populate branches
    const sel = document.getElementById("npBranch");
    sel.innerHTML = window.BMB_SEED.branches.map(b => `<option value="${b.id}">${b.name} (${b.city})</option>`).join("");
    showStep("new");
  });
  document.getElementById("backFromNew").addEventListener("click", () => showStep("role"));

  // Login
  document.getElementById("doLogin").addEventListener("click", () => {
    const id = document.getElementById("loginId").value.trim();
    const pass = document.getElementById("loginPass").value;
    if (!id || !pass) {
      toast("Enter ID and password", "error");
      return;
    }
    const user = window.BMB_SEED.findUser(id, pass);
    if (!user) {
      toast("Invalid credentials", "error");
      return;
    }
    if (user.role === "CUSTOMER") {
      toast("Customer accounts cannot access the engine console. Contact your branch.", "error");
      return;
    }
    window.BMB_AUTH.login(user);
    toast(`Welcome, ${user.name}`, "success");
    setTimeout(() => { window.location.href = "dashboard.html"; }, 600);
  });

  // New profile submit
  document.getElementById("submitNewProfile").addEventListener("click", () => {
    const name = document.getElementById("npName").value.trim();
    const email = document.getElementById("npEmail").value.trim();
    const role = document.getElementById("npRole").value;
    const branchId = document.getElementById("npBranch").value;
    if (!name || !email) {
      toast("Name and email required", "error");
      return;
    }
    const req = {
      id: "REQ" + Date.now().toString().slice(-6),
      name, email, requestedRole: role, branchId,
      status: "PENDING", createdAt: Date.now()
    };
    window.BMB_SEED.addPendingProfile(req);
    toast("Request submitted. A Leader must approve it before you can sign in.", "success");
    showStep("role");
  });
})();
