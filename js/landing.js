(function () {
  const modal = document.getElementById("signInModal");
  const stepRole = document.getElementById("stepRole");
  const stepCreds = document.getElementById("stepCreds");
  const stepNew = document.getElementById("stepNewProfile");
  const title = document.getElementById("signinTitle");
  let selectedRole = null;
  let demoEntry = false;
  const authNotice = window.BMB_AUTH.consumeNotice();
  if (authNotice) toast(authNotice, "error");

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
    }, 3500);
  }

  function openModal() {
    demoEntry = false;
    modal.classList.add("open");
    showStep("role");
  }

  function openDemoModal() {
    demoEntry = true;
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
    title.textContent = name === "role" ? "Choose a sign-in" : name === "creds" ? "Sign In" : "Request Customer ID";
  }

  ["openSignInBtn", "openSignInBtn3"].forEach(id => {
    const element = document.getElementById(id);
    if (element) element.addEventListener("click", openModal);
  });
  document.getElementById("openSimulationBtn").addEventListener("click", openDemoModal);
  const engineIcon = document.getElementById("engineSvg");
  engineIcon.addEventListener("click", openDemoModal);
  engineIcon.addEventListener("keydown", event => {
    if (event.key === "Enter" || event.key === " ") {
      event.preventDefault();
      openDemoModal();
    }
  });
  const mobileMenuButton = document.getElementById("mobileMenuBtn");
  const navLinks = document.getElementById("primaryNavLinks");
  mobileMenuButton.addEventListener("click", () => {
    const isOpen = navLinks.classList.toggle("open");
    mobileMenuButton.setAttribute("aria-expanded", String(isOpen));
    mobileMenuButton.setAttribute("aria-label", isOpen ? "Close menu" : "Open menu");
    mobileMenuButton.textContent = isOpen ? "×" : "☰";
  });
  navLinks.querySelectorAll("a, button").forEach(link => {
    link.addEventListener("click", () => {
      navLinks.classList.remove("open");
      mobileMenuButton.setAttribute("aria-expanded", "false");
      mobileMenuButton.setAttribute("aria-label", "Open menu");
      mobileMenuButton.textContent = "☰";
    });
  });
  document.getElementById("closeSignIn").addEventListener("click", closeModal);
  modal.addEventListener("click", event => {
    if (event.target === modal) closeModal();
  });

  document.querySelectorAll(".role-card").forEach(card => {
    card.addEventListener("click", () => {
      selectedRole = card.dataset.role;
      const sampleId = window.BMB_SEED.roleExamples[selectedRole];
      document.getElementById("roleHint").textContent =
        `Signing in as ${selectedRole.replace("_", " ")}${demoEntry ? " for a simulated-only demo" : ""}`;
      document.getElementById("demoHint").textContent =
        `Development account ID: ${sampleId}. Use the local password configured for the backend.${demoEntry ? " The demo simulation does not post transactions or change bank data." : ""}`;
      document.getElementById("loginId").value = sampleId;
      document.getElementById("loginPass").value = "";
      showStep("creds");
    });
  });

  document.getElementById("backToRole").addEventListener("click", () => showStep("role"));
  document.getElementById("goNewProfile").addEventListener("click", async () => {
    const branchSelect = document.getElementById("npBranch");
    try {
      const branches = await window.BMB_API.branches();
      branchSelect.replaceChildren(...branches.map(branch => {
        const option = document.createElement("option");
        option.value = branch.id;
        option.textContent = `${branch.name} (${branch.city})`;
        return option;
      }));
      showStep("new");
    } catch (error) {
      toast(error.message, "error");
    }
  });
  document.getElementById("backFromNew").addEventListener("click", () => showStep("role"));

  async function login() {
    const identity = document.getElementById("loginId").value.trim();
    const password = document.getElementById("loginPass").value;
    const button = document.getElementById("doLogin");
    if (!identity || !password) {
      toast("Enter your account ID and password", "error");
      return;
    }
    button.disabled = true;
    try {
      const response = await window.BMB_API.login(identity, password);
      window.BMB_AUTH.login(response);
      const user = response.user;
      if (user.role !== selectedRole) {
        await window.BMB_AUTH.logout();
        toast("Choose the role that matches this account", "error");
        return;
      }
      if (!window.BMB_AUTH.canAccessDashboard()) {
        await window.BMB_AUTH.logout();
        toast("Customer self-service is not part of the engine console yet.", "error");
        return;
      }
      toast(`Welcome, ${user.name}`, "success");
      if (demoEntry) {
        sessionStorage.setItem("bmb_dashboard_demo_autostart", "true");
      } else {
        sessionStorage.removeItem("bmb_dashboard_demo_autostart");
      }
      window.location.replace("dashboard.html");
    } catch (error) {
      toast(error.message, "error");
    } finally {
      button.disabled = false;
    }
  }

  document.getElementById("doLogin").addEventListener("click", login);
  document.getElementById("loginPass").addEventListener("keydown", event => {
    if (event.key === "Enter") login();
  });

  document.getElementById("submitNewProfile").addEventListener("click", async () => {
    const name = document.getElementById("npName").value.trim();
    const email = document.getElementById("npEmail").value.trim();
    const requestedRole = document.getElementById("npRole").value;
    const branchId = document.getElementById("npBranch").value;
    if (!name || !email || !branchId) {
      toast("Name, email, and branch are required", "error");
      return;
    }
    const button = document.getElementById("submitNewProfile");
    button.disabled = true;
    try {
      const result = await window.BMB_API.submitProfile({ name, email, requestedRole, branchId });
      toast(`Request ${result.requestId} submitted with status ${result.status}. The Manager must approve it.`, "success");
      document.getElementById("npName").value = "";
      document.getElementById("npEmail").value = "";
      showStep("role");
    } catch (error) {
      toast(error.message, "error");
    } finally {
      button.disabled = false;
    }
  });
})();
