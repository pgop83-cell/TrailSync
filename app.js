const els = {
  btnGps: document.getElementById("btn-gps"),
  btnDemo: document.getElementById("btn-demo"),
  btnManual: document.getElementById("btn-manual"),
  manualLat: document.getElementById("manual-lat"),
  manualLon: document.getElementById("manual-lon"),
  statusBadge: document.getElementById("status-badge"),
  locationLabel: document.getElementById("location-label"),
  coordsText: document.getElementById("coords-text"),
  statusMessage: document.getElementById("status-message"),
  waveHeight: document.getElementById("wave-height"),
  waveDir: document.getElementById("wave-dir"),
  swellHeight: document.getElementById("swell-height"),
  swellDetails: document.getElementById("swell-details"),
  windSpeed: document.getElementById("wind-speed"),
  windDir: document.getElementById("wind-dir"),
  visibilityRating: document.getElementById("visibility-rating"),
  visibilityDesc: document.getElementById("visibility-desc"),
  surfaceVisibilityText: document.getElementById("surface-visibility-text"),
  swellBehaviorText: document.getElementById("swell-behavior-text"),
  wavePeriod: document.getElementById("wave-period"),
  seaTemp: document.getElementById("sea-temp"),
  lastUpdated: document.getElementById("last-updated"),
  hourlyTbody: document.getElementById("hourly-tbody"),
};

function degToCompass(deg) {
  if (deg === null || deg === undefined || Number.isNaN(Number(deg))) return "--";
  const dirs = ["N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSO", "SO", "OSO", "O", "ONO", "NO", "NNO"];
  const idx = Math.round(((Number(deg) % 360) / 22.5)) % 16;
  return `${dirs[idx]} (${Math.round(deg)}°)`;
}

function setStatus(type, badgeText, msg) {
  els.statusBadge.className = `badge ${type || ""}`.trim();
  els.statusBadge.textContent = badgeText;
  els.statusMessage.textContent = msg;
}

/**
 * Calcula una estimación práctica de visibilidad en el mar a partir de
 * altura de ola (m), velocidad de viento (kt) y periodo del swell (s).
 */
function evaluateSeaVisibility({ waveM, windKt, swellPeriodS }) {
  let score = 100;
  if (typeof waveM === "number") {
    if (waveM > 2.5) score -= 35;
    else if (waveM > 1.5) score -= 20;
    else if (waveM > 0.8) score -= 8;
  }
  if (typeof windKt === "number") {
    if (windKt > 22) score -= 35;
    else if (windKt > 14) score -= 20;
    else if (windKt > 8) score -= 8;
  }
  if (typeof swellPeriodS === "number" && swellPeriodS >= 12 && (windKt ?? 0) < 12) {
    score += 5;
  }
  score = Math.max(10, Math.min(100, score));

  if (score >= 80) {
    return {
      label: "Alta",
      short: "Alta",
      desc: "Mar calmo o con swell ordenado y poco chop",
      surface: "Buena visibilidad de superficie y horizonte despejado por escaso rizado de viento (chop). Si el fondo y la costa lo permiten, las condiciones son favorables para observar rompientes y líneas de swell.",
      swell: "El tren de olas se distingue con claridad. Periodos moderados o largos facilitan leer series y agrupamientos sin exceso de espuma desordenada."
    };
  }
  if (score >= 50) {
    return {
      label: "Moderada",
      short: "Moderada",
      desc: "Rizado de viento o marejada parcial",
      surface: "La presencia de viento o marejada genera crestas blancas y rizado que reducen la lectura fina de detalles lejanos y del agua.",
      swell: "El swell principal convive con ola de viento. Observa el periodo (s) y la dirección para separar el swell de fondo del mar de viento local."
    };
  }
  return {
    label: "Reducida",
    short: "Baja",
    desc: "Oleaje marcado, espuma o viento fuerte",
    surface: "Mar agitado con abundante espuma, salpicaduras y rompientes frecuentes que limitan la visibilidad práctica y exigen precaución.",
    swell: "Energía alta o mar cruzado/desordenado. Evita aproximarte a zonas rocosas, espigones o rompientes potentes sin evaluar bien el entorno."
  };
}

async function fetchMarineData(lat, lon) {
  const marineUrl = new URL("https://marine-api.open-meteo.com/v1/marine");
  marineUrl.searchParams.set("latitude", lat);
  marineUrl.searchParams.set("longitude", lon);
  marineUrl.searchParams.set("current", [
    "wave_height",
    "wave_direction",
    "wave_period",
    "swell_wave_height",
    "swell_wave_direction",
    "swell_wave_period",
    "sea_surface_temperature"
  ].join(","));
  marineUrl.searchParams.set("hourly", [
    "wave_height",
    "swell_wave_height",
    "swell_wave_period",
    "swell_wave_direction"
  ].join(","));
  marineUrl.searchParams.set("forecast_days", "2");
  marineUrl.searchParams.set("timezone", "auto");

  const windUrl = new URL("https://api.open-meteo.com/v1/forecast");
  windUrl.searchParams.set("latitude", lat);
  windUrl.searchParams.set("longitude", lon);
  windUrl.searchParams.set("current", "wind_speed_10m,wind_direction_10m");
  windUrl.searchParams.set("hourly", "wind_speed_10m");
  windUrl.searchParams.set("wind_speed_unit", "kn");
  windUrl.searchParams.set("forecast_days", "2");
  windUrl.searchParams.set("timezone", "auto");

  const [marineRes, windRes] = await Promise.all([fetch(marineUrl), fetch(windUrl)]);
  if (!marineRes.ok || !windRes.ok) {
    throw new Error("No se pudo consultar la API marina/meteorológica.");
  }
  const marine = await marineRes.json();
  const wind = await windRes.json();
  return { marine, wind };
}

function renderMarineData(lat, lon, accuracy, { marine, wind }, labelOverride = null) {
  els.locationLabel.textContent = labelOverride || `Punto GPS (${lat.toFixed(4)}, ${lon.toFixed(4)})`;
  els.coordsText.textContent = `Lat: ${lat.toFixed(5)} | Lon: ${lon.toFixed(5)} | Precisión: ${
    accuracy != null ? `±${Math.round(accuracy)} m` : "manual/demo"
  }`;

  const mc = marine.current || {};
  const wc = wind.current || {};

  const waveM = mc.wave_height;
  const swellM = mc.swell_wave_height;
  const swellS = mc.swell_wave_period;
  const waveS = mc.wave_period;
  const windKt = wc.wind_speed_10m;

  els.waveHeight.textContent = waveM != null ? `${waveM.toFixed(1)} m` : "-- m";
  els.waveDir.textContent = `Dirección: ${degToCompass(mc.wave_direction)}`;

  els.swellHeight.textContent = swellM != null ? `${swellM.toFixed(1)} m` : "-- m";
  els.swellDetails.textContent = `Periodo: ${swellS != null ? `${swellS.toFixed(0)} s` : "-- s"} | Dir: ${degToCompass(mc.swell_wave_direction)}`;

  els.windSpeed.textContent = windKt != null ? `${Math.round(windKt)} kt` : "-- kt";
  els.windDir.textContent = `Dirección: ${degToCompass(wc.wind_direction_10m)}`;

  els.wavePeriod.textContent = waveS != null ? `${waveS.toFixed(0)} s` : "-- s";
  els.seaTemp.textContent = mc.sea_surface_temperature != null ? `${mc.sea_surface_temperature.toFixed(1)} °C` : "-- °C";
  els.lastUpdated.textContent = new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });

  const vis = evaluateSeaVisibility({ waveM, windKt, swellPeriodS: swellS });
  els.visibilityRating.textContent = vis.label;
  els.visibilityDesc.textContent = vis.desc;
  els.surfaceVisibilityText.textContent = vis.surface;
  els.swellBehaviorText.textContent = vis.swell;

  // Render próximas 12 horas
  const times = marine.hourly?.time || [];
  const rows = [];
  const now = Date.now();
  let count = 0;

  for (let i = 0; i < times.length && count < 12; i++) {
    const tMs = new Date(times[i]).getTime();
    if (tMs < now - 3600 * 1000) continue;

    const hWave = marine.hourly.wave_height?.[i];
    const hSwell = marine.hourly.swell_wave_height?.[i];
    const hPeriod = marine.hourly.swell_wave_period?.[i];
    const hDir = marine.hourly.swell_wave_direction?.[i];
    const hWind = wind.hourly?.wind_speed_10m?.[i];

    const hVis = evaluateSeaVisibility({ waveM: hWave, windKt: hWind, swellPeriodS: hPeriod });
    const hhmm = new Date(times[i]).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });

    rows.push(`
      <tr>
        <td>${hhmm}</td>
        <td>${hWave != null ? `${hWave.toFixed(1)} m` : "--"}</td>
        <td>${hSwell != null ? `${hSwell.toFixed(1)} m / ${hPeriod != null ? `${Math.round(hPeriod)} s` : "--"}` : "--"}</td>
        <td>${degToCompass(hDir)}</td>
        <td>${hWind != null ? `${Math.round(hWind)} kt` : "--"}</td>
        <td>${hVis.short}</td>
      </tr>
    `);
    count++;
  }

  els.hourlyTbody.innerHTML = rows.length
    ? rows.join("")
    : `<tr><td colspan="6" class="empty-row">No hay datos horarios disponibles.</td></tr>`;

  setStatus("ok", "GPS activo", "Datos marinos actualizados para tu ubicación.");
}

async function loadForCoords(lat, lon, accuracy = null, labelOverride = null) {
  setStatus("", "Consultando…", "Obteniendo estado del mar, swell y viento para estas coordenadas…");
  try {
    const data = await fetchMarineData(lat, lon);
    renderMarineData(lat, lon, accuracy, data, labelOverride);
  } catch (err) {
    setStatus("err", "Error de red", `${err.message} Puedes probar con el modo Demo o comprobar tu conexión.`);
  }
}

function requestGps() {
  if (!("geolocation" in navigator)) {
    setStatus("warn", "Sin soporte GPS", "Tu navegador no soporta geolocalización. Introduce coordenadas manualmente o usa Demo.");
    return;
  }

  setStatus("", "Localizando…", "Solicitando permiso de ubicación GPS…");
  navigator.geolocation.getCurrentPosition(
    (pos) => {
      const { latitude, longitude, accuracy } = pos.coords;
      els.manualLat.value = latitude.toFixed(4);
      els.manualLon.value = longitude.toFixed(4);
      loadForCoords(latitude, longitude, accuracy);
    },
    (err) => {
      const msg = err.code === 1
        ? "Permiso de ubicación denegado. Actívalo en el navegador, usa coordenadas manuales o pulsa Demo."
        : "No se pudo obtener señal GPS. Reintenta o usa coordenadas manuales / Demo.";
      setStatus("warn", "GPS no disponible", msg);
    },
    { enableHighAccuracy: true, timeout: 12000, maximumAge: 60000 }
  );
}

function loadDemo() {
  const nowIso = new Date().toISOString().slice(0, 13) + ":00";
  const hours = Array.from({ length: 12 }, (_, i) => {
    const d = new Date(Date.now() + i * 3600 * 1000);
    return d.toISOString();
  });

  const demoData = {
    marine: {
      current: {
        wave_height: 1.3,
        wave_direction: 315,
        wave_period: 10,
        swell_wave_height: 1.2,
        swell_wave_direction: 310,
        swell_wave_period: 13,
        sea_surface_temperature: 15.4
      },
      hourly: {
        time: hours,
        wave_height: hours.map((_, i) => 1.3 + Math.sin(i / 2) * 0.2),
        swell_wave_height: hours.map((_, i) => 1.2 + Math.cos(i / 3) * 0.15),
        swell_wave_period: hours.map(() => 13),
        swell_wave_direction: hours.map(() => 310)
      }
    },
    wind: {
      current: {
        wind_speed_10m: 9,
        wind_direction_10m: 45
      },
      hourly: {
        time: hours,
        wind_speed_10m: hours.map((_, i) => 8 + (i % 4) * 2)
      }
    }
  };

  renderMarineData(43.4628, -3.7899, 15, demoData, "Costa Cantábrica (Modo Demo)");
  setStatus("warn", "Modo Demo", "Mostrando datos simulados de ejemplo (Santander / Cantábrico).");
}

els.btnGps.addEventListener("click", requestGps);
els.btnDemo.addEventListener("click", loadDemo);
els.btnManual.addEventListener("click", () => {
  const lat = parseFloat(els.manualLat.value);
  const lon = parseFloat(els.manualLon.value);
  if (Number.isNaN(lat) || Number.isNaN(lon) || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
    setStatus("warn", "Coordenadas inválidas", "Introduce una latitud entre -90 y 90 y longitud entre -180 y 180.");
    return;
  }
  loadForCoords(lat, lon, null, `Punto manual (${lat.toFixed(4)}, ${lon.toFixed(4)})`);
});

if ("serviceWorker" in navigator) {
  window.addEventListener("load", () => {
    navigator.serviceWorker.register("./sw.js").catch(() => {});
  });
}

// Intentar obtener GPS automáticamente al abrir
requestGps();
