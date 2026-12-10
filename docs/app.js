(() => {
  const LOITERING_LIMIT_MS = 12000; // Shorter interactive demo threshold in browser mode
  const HIGH_ALERT_COOLDOWN_MS = 10000;

  const els = {
    peoplePill: document.getElementById("peoplePill"),
    fpsPill: document.getElementById("fpsPill"),
    statusPill: document.getElementById("statusPill"),
    modeSimBtn: document.getElementById("modeSimBtn"),
    modeApiBtn: document.getElementById("modeApiBtn"),
    backendUrl: document.getElementById("backendUrl"),
    connectBtn: document.getElementById("connectBtn"),
    feedHint: document.getElementById("feedHint"),
    simCanvas: document.getElementById("simCanvas"),
    liveStreamImg: document.getElementById("liveStreamImg"),
    zoneBadge: document.getElementById("zoneBadge"),
    riskValue: document.getElementById("riskValue"),
    riskLevel: document.getElementById("riskLevel"),
    riskBar: document.getElementById("riskBar"),
    loiterFlag: document.getElementById("loiterFlag"),
    sourceFlag: document.getElementById("sourceFlag"),
    incidentLog: document.getElementById("incidentLog"),
    incidentCount: document.getElementById("incidentCount"),
  };

  const ctx = els.simCanvas.getContext("2d");
  const isLocalOrigin = window.location.protocol.startsWith("http") &&
    !window.location.hostname.endsWith("github.io");

  const state = {
    mode: isLocalOrigin ? "api" : "sim",
    backendBase: isLocalOrigin ? window.location.origin : "http://localhost:8080",
    scenario: "patrol",
    pointerPerson: null,
    tick: 0,
    riskScore: 0,
    lastPeopleCount: -1,
    personFirstSeenTime: 0,
    lastHighAlertTime: 0,
    isLoitering: false,
    inRestrictedZone: false,
    incidents: [],
    apiTimer: null,
  };

  els.backendUrl.value = state.backendBase;

  function formatTime(date = new Date()) {
    return date.toTimeString().slice(0, 8);
  }

  function addLocalIncident(msg) {
    state.incidents.push(`[${formatTime()}] ${msg}`);
    if (state.incidents.length > 120) {
      state.incidents.shift();
    }
    renderIncidents(state.incidents);
  }

  function renderIncidents(lines) {
    els.incidentCount.textContent = `${lines.length} events`;
    els.incidentLog.innerHTML = lines
      .map((line) => {
        const isAlert = /UNAUTHORIZED|HIGH RISK|LOITERING/i.test(line);
        const safe = line.replace(/[&<>"]/g, (ch) => (
          { "&": "&amp;", "<": "&lt;", ">": "&gt;", "\"": "&quot;" }[ch]
        ));
        return `<div class="log-line ${isAlert ? "log-line-alert" : ""}">${safe}</div>`;
      })
      .join("");
    els.incidentLog.scrollTop = els.incidentLog.scrollHeight;
  }

  function updateRiskDisplay({ score, level, people, inZone, isLoitering, fps, onlineLabel, isOnline }) {
    const color = score >= 70 ? "#e74c3c" : score >= 35 ? "#f1c40f" : "#2ecc71";
    els.riskValue.textContent = `${score}%`;
    els.riskValue.style.color = color;
    els.riskLevel.textContent = level;
    els.riskLevel.style.color = color;
    els.riskBar.style.width = `${score}%`;
    els.riskBar.style.backgroundColor = color;

    els.peoplePill.textContent = `People: ${people}`;
    els.fpsPill.textContent = `FPS: ${fps}`;
    els.statusPill.textContent = `\u25CF ${onlineLabel}`;
    els.statusPill.className = `pill ${isOnline ? "pill-green" : "pill-red"}`;

    els.zoneBadge.textContent = inZone ? "ZONE BREACH" : "ZONE CLEAR";
    els.zoneBadge.className = `badge ${inZone ? "badge-alert" : ""}`;
    els.loiterFlag.textContent = `Loitering: ${isLoitering ? "Yes" : "No"}`;
    els.sourceFlag.textContent = `Source: ${state.mode === "api" ? "Docker API" : "Browser"}`;
  }

  function evaluateLocalDetection(people, inZone) {
    const now = Date.now();
    if (inZone && !state.inRestrictedZone) {
      state.inRestrictedZone = true;
      addLocalIncident("UNAUTHORIZED ZONE ENTRY");
      state.riskScore = Math.min(100, state.riskScore + 30);
    } else if (!inZone && state.inRestrictedZone) {
      state.inRestrictedZone = false;
      addLocalIncident("Left restricted zone");
    }

    if (people > 0) {
      if (state.personFirstSeenTime === 0) {
        state.personFirstSeenTime = now;
      } else if (!state.isLoitering && now - state.personFirstSeenTime > LOITERING_LIMIT_MS) {
        state.isLoitering = true;
        addLocalIncident(`LOITERING: Person present > ${LOITERING_LIMIT_MS / 1000}s`);
        state.riskScore = Math.min(100, state.riskScore + 15);
      }
    } else {
      state.personFirstSeenTime = 0;
      state.isLoitering = false;
    }

    if (people > 0) {
      state.riskScore = Math.min(100, state.riskScore + 8 * people);
    } else {
      state.riskScore = Math.max(0, state.riskScore - 3);
    }

    if (people !== state.lastPeopleCount) {
      if (people > 0) {
        addLocalIncident(`Person detected (count: ${people})`);
      } else if (state.lastPeopleCount > 0) {
        addLocalIncident("Area clear");
      }
      state.lastPeopleCount = people;
    }

    if (state.riskScore >= 70 && now - state.lastHighAlertTime > HIGH_ALERT_COOLDOWN_MS) {
      addLocalIncident(`HIGH RISK ALERT - score ${state.riskScore}%`);
      state.lastHighAlertTime = now;
    }

    const level = state.riskScore >= 70 ? "HIGH" : state.riskScore >= 35 ? "MEDIUM" : "LOW";
    updateRiskDisplay({
      score: state.riskScore,
      level,
      people,
      inZone: state.inRestrictedZone,
      isLoitering: state.isLoitering,
      fps: "6.7",
      onlineLabel: "SIMULATED",
      isOnline: true,
    });
  }

  function drawSimulationFrame() {
    if (state.mode !== "sim") return;
    state.tick += 1;

    const w = els.simCanvas.width;
    const h = els.simCanvas.height;
    ctx.fillStyle = "#0d1017";
    ctx.fillRect(0, 0, w, h);

    ctx.strokeStyle = "#1c2230";
    ctx.lineWidth = 1;
    for (let x = 0; x < w; x += 40) {
      ctx.beginPath();
      ctx.moveTo(x, 0);
      ctx.lineTo(x, h);
      ctx.stroke();
    }
    for (let y = 0; y < h; y += 40) {
      ctx.beginPath();
      ctx.moveTo(0, y);
      ctx.lineTo(w, y);
      ctx.stroke();
    }

    const zone = { x: 12, y: 12, w: w / 2 - 12, h: h - 24 };
    ctx.fillStyle = "rgba(231, 76, 60, 0.10)";
    ctx.fillRect(zone.x, zone.y, zone.w, zone.h);
    ctx.strokeStyle = "#e74c3c";
    ctx.lineWidth = 2;
    ctx.strokeRect(zone.x, zone.y, zone.w, zone.h);
    ctx.fillStyle = "#e74c3c";
    ctx.font = "bold 17px Segoe UI, sans-serif";
    ctx.fillText("RESTRICTED ZONE", zone.x + 14, zone.y + 28);

    ctx.fillStyle = "#8c92a0";
    ctx.font = "bold 14px Segoe UI, sans-serif";
    ctx.fillText("PUBLIC LOBBY", zone.x + zone.w + 20, zone.y + 26);

    let box = null;
    if (state.pointerPerson) {
      box = { x: state.pointerPerson.x - 32, y: state.pointerPerson.y - 75, w: 64, h: 150 };
    } else if (state.scenario === "zone") {
      box = { x: 150 + Math.sin(state.tick * 0.16) * 45, y: 150, w: 64, h: 150 };
    } else if (state.scenario === "person") {
      box = { x: 520 + Math.cos(state.tick * 0.16) * 55, y: 160, w: 64, h: 150 };
    } else if (state.scenario === "patrol") {
      const phase = (state.tick % 90) / 90;
      if (phase > 0.18 && phase < 0.86) {
        box = { x: 660 - (phase - 0.18) * 720, y: 155, w: 64, h: 150 };
      }
    }

    let people = 0;
    let inZone = false;
    if (box) {
      people = 1;
      inZone = box.x < zone.x + zone.w && box.x + box.w > zone.x &&
               box.y < zone.y + zone.h && box.y + box.h > zone.y;

      ctx.strokeStyle = "#2ecc71";
      ctx.lineWidth = 2;
      ctx.strokeRect(box.x, box.y, box.w, box.h);
      ctx.fillStyle = "#2ecc71";
      ctx.font = "bold 13px Segoe UI, sans-serif";
      ctx.fillText("Person", box.x, Math.max(22, box.y - 8));
    }

    ctx.fillStyle = "#9aa3b5";
    ctx.font = "12px Consolas, monospace";
    ctx.fillText(`SENTINELAI BROWSER DEMO | SCENARIO: ${state.scenario.toUpperCase()}`, 16, h - 16);

    evaluateLocalDetection(people, inZone);
  }

  async function pollDockerBackend() {
    if (state.mode !== "api") return;
    try {
      const res = await fetch(`${state.backendBase}/api/status`, { cache: "no-store" });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const data = await res.json();
      updateRiskDisplay({
        score: data.riskScore ?? 0,
        level: data.riskLevel ?? "LOW",
        people: data.people ?? 0,
        inZone: Boolean(data.inRestrictedZone),
        isLoitering: Boolean(data.isLoitering),
        fps: Number(data.fps ?? 0).toFixed(1),
        onlineLabel: data.cameraOnline ? "LIVE" : (data.demoMode ? "DOCKER SIM" : "OFFLINE"),
        isOnline: Boolean(data.online),
      });
      if (Array.isArray(data.incidents)) {
        renderIncidents(data.incidents);
      }
    } catch (err) {
      updateRiskDisplay({
        score: 0,
        level: "LOW",
        people: 0,
        inZone: false,
        isLoitering: false,
        fps: "--",
        onlineLabel: "DISCONNECTED",
        isOnline: false,
      });
    }
  }

  function setMode(mode) {
    state.mode = mode;
    const isApi = mode === "api";
    els.modeSimBtn.classList.toggle("btn-active", !isApi);
    els.modeApiBtn.classList.toggle("btn-active", isApi);
    els.simCanvas.hidden = isApi;
    els.liveStreamImg.hidden = !isApi;

    if (state.apiTimer) {
      clearInterval(state.apiTimer);
      state.apiTimer = null;
    }

    if (isApi) {
      state.backendBase = els.backendUrl.value.trim().replace(/\/+$/, "") || "http://localhost:8080";
      els.liveStreamImg.src = `${state.backendBase}/stream?t=${Date.now()}`;
      els.feedHint.textContent = `Streaming from ${state.backendBase}/stream`;
      pollDockerBackend();
      state.apiTimer = setInterval(pollDockerBackend, 1000);
    } else {
      els.liveStreamImg.removeAttribute("src");
      els.feedHint.textContent = "Click or drag inside the feed in Browser Demo mode to move subject";
    }
  }

  async function applyScenario(scenario) {
    state.pointerPerson = null;
    if (scenario === "reset") {
      state.riskScore = 0;
      state.lastPeopleCount = -1;
      state.personFirstSeenTime = 0;
      state.lastHighAlertTime = 0;
      state.isLoitering = false;
      state.inRestrictedZone = false;
      state.scenario = "clear";
      if (state.mode === "sim") {
        addLocalIncident("Risk state reset");
      }
    } else {
      state.scenario = scenario;
    }

    if (state.mode === "api") {
      try {
        await fetch(`${state.backendBase}/api/simulate?scenario=${encodeURIComponent(scenario)}`, {
          method: "POST",
        });
        await pollDockerBackend();
      } catch (err) {
        addLocalIncident(`Backend command failed: ${err.message}`);
      }
    }
  }

  function updatePointerFromEvent(evt) {
    if (state.mode !== "sim") return;
    const rect = els.simCanvas.getBoundingClientRect();
    const x = ((evt.clientX - rect.left) / rect.width) * els.simCanvas.width;
    const y = ((evt.clientY - rect.top) / rect.height) * els.simCanvas.height;
    state.pointerPerson = { x, y };
  }

  let dragging = false;
  els.simCanvas.addEventListener("pointerdown", (e) => {
    dragging = true;
    updatePointerFromEvent(e);
  });
  els.simCanvas.addEventListener("pointermove", (e) => {
    if (dragging) updatePointerFromEvent(e);
  });
  window.addEventListener("pointerup", () => {
    dragging = false;
  });

  els.modeSimBtn.addEventListener("click", () => setMode("sim"));
  els.modeApiBtn.addEventListener("click", () => setMode("api"));
  els.connectBtn.addEventListener("click", () => setMode("api"));

  document.querySelectorAll(".scenario-btn").forEach((btn) => {
    btn.addEventListener("click", () => applyScenario(btn.dataset.scenario));
  });

  addLocalIncident("System started");
  setMode(state.mode);
  setInterval(drawSimulationFrame, 150);
})();
