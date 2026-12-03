(function () {
  const form = document.getElementById("loginForm");
  if (!form) return;

  form.addEventListener("submit", async (e) => {
    e.preventDefault();
    const btn = e.target.querySelector('[type="submit"]');
    const originalHtml = btn.innerHTML;
    btn.disabled = true;
    try {
      const response = await window.BMB_API.login(
        document.getElementById("email").value.trim(),
        document.getElementById("password").value
      );
      window.BMB_AUTH.login(response);
      if (!window.BMB_AUTH.canAccessDashboard()) {
        await window.BMB_AUTH.logout();
        throw new Error("This account cannot access the engine console.");
      }
      window.location.replace("dashboard.html");
    } catch (error) {
      document.querySelector(".login-footer").textContent = error.message;
    } finally {
      btn.disabled = false;
      btn.innerHTML = originalHtml;
    }
  });
})();
