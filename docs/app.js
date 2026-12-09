(function () {
  const root = document.documentElement;
  const themeBtn = document.getElementById("theme-toggle");
  const themeLabel = themeBtn?.querySelector(".theme-label");

  const savedTheme = localStorage.getItem("blkwp_theme");
  const initialTheme = savedTheme === "dark" || savedTheme === "light" ? savedTheme : "light";
  applyTheme(initialTheme);

  themeBtn?.addEventListener("click", () => {
    const next = root.getAttribute("data-theme") === "dark" ? "light" : "dark";
    applyTheme(next);
    localStorage.setItem("blkwp_theme", next);
  });

  function applyTheme(theme) {
    root.setAttribute("data-theme", theme);
    if (themeLabel) {
      themeLabel.textContent = theme === "dark" ? "Light" : "Dark";
    }
  }

  // Interactive Lockdown Preview
  const simToggle = document.getElementById("sim-toggle");
  const simCard = document.getElementById("sim-card");
  const simPill = document.getElementById("sim-pill");
  const simHeading = document.getElementById("sim-heading");
  const simSub = document.getElementById("sim-sub");
  const simPackets = document.getElementById("sim-packets");
  const simCalls = document.getElementById("sim-calls");
  const simNotifs = document.getElementById("sim-notifs");
  const simWaState = document.getElementById("sim-wa-state");
  const simCallState = document.getElementById("sim-call-state");
  const simUiState = document.getElementById("sim-ui-state");

  let locked = false;
  let packets = 0;
  let calls = 0;
  let notifs = 0;
  let timer = null;

  simToggle?.addEventListener("click", () => {
    locked = !locked;
    renderSim();

    if (locked) {
      packets += 14;
      calls += 1;
      notifs += 3;
      updateCounters();
      timer = window.setInterval(() => {
        packets += 4;
        if (packets % 12 === 0) notifs += 1;
        updateCounters();
      }, 1400);
    } else if (timer !== null) {
      window.clearInterval(timer);
      timer = null;
    }
  });

  function updateCounters() {
    if (simPackets) simPackets.textContent = String(packets);
    if (simCalls) simCalls.textContent = String(calls);
    if (simNotifs) simNotifs.textContent = String(notifs);
  }

  function renderSim() {
    if (!simCard || !simPill || !simToggle) return;
    simCard.classList.toggle("is-locked", locked);
    simPill.classList.toggle("is-locked", locked);
    simPill.classList.toggle("is-standby", !locked);
    simPill.textContent = locked ? "LOCKED DOWN" : "STANDBY";

    if (simHeading) simHeading.textContent = locked ? "Complete Isolation Active" : "Ready to Lock Down";
    if (simSub) {
      simSub.textContent = locked
        ? "0 network, 0 notifications, 0 calls"
        : "WhatsApp & WhatsApp Business armed";
    }
    simToggle.textContent = locked ? "RELEASE LOCKDOWN" : "LOCK DOWN WHATSAPP";

    setTag(simWaState, locked ? "Blackholed" : "Online", locked);
    setTag(simCallState, locked ? "Auto-Declined" : "Allowed", locked);
    setTag(simUiState, locked ? "Blocked" : "Allowed", locked);
  }

  function setTag(el, text, blocked) {
    if (!el) return;
    el.textContent = text;
    el.classList.toggle("is-blocked", blocked);
  }

  // Copy buttons
  document.querySelectorAll(".copy-btn").forEach((btn) => {
    btn.addEventListener("click", async () => {
      const text = btn.getAttribute("data-copy") || "";
      try {
        await navigator.clipboard.writeText(text);
        const orig = btn.textContent;
        btn.textContent = "Copied";
        window.setTimeout(() => {
          btn.textContent = orig;
        }, 1500);
      } catch {
        btn.textContent = "Failed";
      }
    });
  });
})();
