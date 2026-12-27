<script setup>
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { Play, Pause, Square, X, AlertTriangle, Navigation, Compass, Zap, Clock, Sparkles } from 'lucide-vue-next'

const props = defineProps({
  bins:            { type: Array, default: () => [] },
  complaints:      { type: Array, default: () => [] },
  workers:         { type: Array, default: () => [] },
  workerLocations: { type: Array, default: () => [] },
})

const emit = defineEmits(['assign-worker', 'simulate-surge'])

const mapContainer    = ref(null)
const webglSupported  = ref(true)
const mapReady        = ref(false)
const loadError       = ref('')
const selectedBin     = ref(null)
const selectedWorker  = ref('')
const touring         = ref(false)
const orbiting        = ref(false)
const forecastHours   = ref(0)
const forecastPlaying = ref(false)
const filterMode      = ref('ALL')
const introProgress   = ref(0)

// Live work simulation state
const demoRunning       = ref(false)
const simBinOverrides   = ref({})   // binId -> simulated fill (0..100)
const simCleanedCount   = ref(0)
const simPointsAwarded  = ref(0)
const activeWorkBinId   = ref(null) // bin currently being cleaned
const burstBinId        = ref(null) // bin showing emerald completion ripple
const burstProgress     = ref(0)
const simPhaseLabel     = ref('')   // ALERT | DISPATCH | EN_ROUTE | CLEANING | CLEANED
const activeSimRoute    = ref(null) // { worker, from: [lng,lat], to: [lng,lat], progress: 0..1 }
const activityFeed      = ref([
  { id: 1, color: '#38bdf8', text: 'System online · Monitoring Bengaluru zones' },
  { id: 2, color: '#fbbf24', text: 'Simulated telemetry feed active' },
])

let feedCounter     = 3
let map             = null
let maplibregl      = null
let animFrameId     = null
let tourTimer       = null
let orbitTimer      = null
let forecastTimer   = null
let demoCancelled   = false
let tourIndex       = 0
let workerMarkers   = []
let binLabelMarkers = []
let reducedMotion   = false

const MAX_COLUMN_HEIGHT = 480
const SHELL_RADIUS_DEG  = 0.00148
const CORE_RADIUS_DEG   = 0.00120

const zones = [
  { id: 'ALL', label: 'All city',    center: [77.610, 12.960], zoom: 11.9, pitch: 58, bearing: -18 },
  { id: 'MG',  label: 'MG Road',     center: [77.6066, 12.9756], zoom: 15.1, pitch: 64, bearing: -28 },
  { id: 'KOR', label: 'Koramangala', center: [77.6245, 12.9352], zoom: 15.0, pitch: 62, bearing: 18 },
  { id: 'IND', label: 'Indiranagar', center: [77.6408, 12.9784], zoom: 15.0, pitch: 62, bearing: -42 },
  { id: 'HSR', label: 'HSR Layout',  center: [77.6446, 12.9121], zoom: 15.0, pitch: 62, bearing: 30 },
]

const wasteTypeColors = {
  ORGANIC:      '#2e8b57',
  PLASTIC:      '#2b7a9b',
  E_WASTE:      '#645896',
  MEDICAL:      '#a64d5e',
  CONSTRUCTION: '#b56d38',
  MIXED:        '#4f6d8a',
}

function wasteColor(type) {
  return wasteTypeColors[(type || 'MIXED').toUpperCase()] || '#4f6d8a'
}

function pushFeed(color, text) {
  activityFeed.value = [
    { id: feedCounter++, color, text },
    ...activityFeed.value,
  ].slice(0, 3)
}

function projectedFill(bin) {
  if (Object.prototype.hasOwnProperty.call(simBinOverrides.value, bin.binId)) {
    return simBinOverrides.value[bin.binId]
  }
  const base = Number(bin.currentFill || 0)
  if (forecastHours.value <= 0 || bin.ratePerHour == null) return Math.min(100, Math.max(0, base))
  return Math.min(100, Math.max(0, Math.round((base + Number(bin.ratePerHour) * forecastHours.value) * 10) / 10))
}

const projectedBins = computed(() => {
  return props.bins.map(b => {
    const fill = projectedFill(b)
    return {
      ...b,
      projectedFill: fill,
      isCritical: fill > 80,
      isWarn: fill >= 50 && fill <= 80,
      typeColor: wasteColor(b.wasteType),
    }
  })
})

const filteredBins = computed(() => {
  if (filterMode.value === 'CRITICAL') return projectedBins.value.filter(b => b.isCritical)
  return projectedBins.value
})

const criticalCount = computed(() => projectedBins.value.filter(b => b.isCritical).length)

const urgentBins = computed(() => {
  return [...projectedBins.value].sort((a, b) => {
    if (a.isCritical !== b.isCritical) return a.isCritical ? -1 : 1
    if (a.overflowSoon !== b.overflowSoon) return a.overflowSoon ? -1 : 1
    return b.projectedFill - a.projectedFill
  })
})

function hasWebGL() {
  try {
    const canvas = document.createElement('canvas')
    return !!(window.WebGLRenderingContext && (canvas.getContext('webgl2') || canvas.getContext('webgl')))
  } catch {
    return false
  }
}

function binColor(fill) {
  if (fill > 80) return '#c94040'
  if (fill >= 50) return '#d49027'
  return '#2e9e68'
}

function squareCoords(lng, lat, half) {
  return [[
    [lng - half, lat - half],
    [lng + half, lat - half],
    [lng + half, lat + half],
    [lng - half, lat + half],
    [lng - half, lat - half],
  ]]
}

function buildShellGeoJson() {
  return {
    type: 'FeatureCollection',
    features: filteredBins.value
      .filter(b => b.latitude != null && b.longitude != null)
      .map(b => ({
        type: 'Feature',
        properties: { binId: b.binId, isCritical: b.isCritical, typeColor: b.typeColor },
        geometry: { type: 'Polygon', coordinates: squareCoords(b.longitude, b.latitude, SHELL_RADIUS_DEG) },
      })),
  }
}

function buildCoreGeoJson() {
  const ease = reducedMotion ? 1 : introProgress.value
  return {
    type: 'FeatureCollection',
    features: filteredBins.value
      .filter(b => b.latitude != null && b.longitude != null)
      .map(b => {
        const fill = b.projectedFill
        const targetHeight = Math.max(16, (fill / 100) * MAX_COLUMN_HEIGHT)
        return {
          type: 'Feature',
          properties: {
            binId:           b.binId,
            binName:         b.binName,
            wasteType:       b.wasteType,
            currentFill:     fill,
            predictionLabel: b.predictionLabel,
            overflowSoon:    !!b.overflowSoon,
            height:          Math.max(8, targetHeight * ease),
            color:           binColor(fill),
            isCritical:      b.isCritical,
          },
          geometry: { type: 'Polygon', coordinates: squareCoords(b.longitude, b.latitude, CORE_RADIUS_DEG) },
        }
      }),
  }
}

function buildHeatGeoJson() {
  const features = []
  for (const b of projectedBins.value) {
    if (b.latitude == null || b.longitude == null) continue
    features.push({
      type: 'Feature',
      properties: { weight: Math.max(0.15, b.projectedFill / 100) },
      geometry: { type: 'Point', coordinates: [b.longitude, b.latitude] },
    })
  }
  for (const c of props.complaints) {
    if (c.latitude == null || c.longitude == null || c.status === 'CLEANED') continue
    features.push({
      type: 'Feature',
      properties: { weight: c.priority === 'URGENT' ? 1.0 : c.priority === 'HIGH' ? 0.75 : 0.45 },
      geometry: { type: 'Point', coordinates: [c.longitude, c.latitude] },
    })
  }
  return { type: 'FeatureCollection', features }
}

function buildCriticalPointsGeoJson() {
  return {
    type: 'FeatureCollection',
    features: filteredBins.value
      .filter(b => b.isCritical && b.latitude != null && b.longitude != null)
      .map(b => ({
        type: 'Feature',
        properties: { binId: b.binId },
        geometry: { type: 'Point', coordinates: [b.longitude, b.latitude] },
      })),
  }
}

function buildCategoryHalosGeoJson() {
  return {
    type: 'FeatureCollection',
    features: filteredBins.value
      .filter(b => b.latitude != null && b.longitude != null)
      .map(b => ({
        type: 'Feature',
        properties: { color: b.typeColor },
        geometry: { type: 'Point', coordinates: [b.longitude, b.latitude] },
      })),
  }
}

function buildActiveWorkGeoJson() {
  if (!activeWorkBinId.value) return { type: 'FeatureCollection', features: [] }
  const b = projectedBins.value.find(x => x.binId === activeWorkBinId.value)
  if (!b) return { type: 'FeatureCollection', features: [] }
  return {
    type: 'FeatureCollection',
    features: [{
      type: 'Feature',
      properties: {},
      geometry: { type: 'Point', coordinates: [b.longitude, b.latitude] },
    }],
  }
}

function buildBurstGeoJson() {
  if (!burstBinId.value) return { type: 'FeatureCollection', features: [] }
  const b = projectedBins.value.find(x => x.binId === burstBinId.value)
  if (!b) return { type: 'FeatureCollection', features: [] }
  return {
    type: 'FeatureCollection',
    features: [{
      type: 'Feature',
      properties: {},
      geometry: { type: 'Point', coordinates: [b.longitude, b.latitude] },
    }],
  }
}

function buildActiveRoutes() {
  const routes = []
  for (const w of props.workerLocations) {
    const assigned = props.complaints.filter(
      c => c.assignedWorker === w.username && c.status !== 'CLEANED' && c.status !== 'REJECTED'
        && c.latitude != null && c.longitude != null
    )
    if (assigned.length === 0) continue
    routes.push({
      worker: w.username,
      displayName: w.displayName || w.username,
      coords: [[w.longitude, w.latitude], ...assigned.map(c => [c.longitude, c.latitude])],
    })
  }
  return routes
}

function buildVisitOrderGeoJson() {
  const features = buildActiveRoutes().map(r => ({
    type: 'Feature',
    properties: { worker: r.worker, label: `Visit order: ${r.displayName}`, sim: false },
    geometry: { type: 'LineString', coordinates: r.coords },
  }))
  if (activeSimRoute.value) {
    features.push({
      type: 'Feature',
      properties: { worker: activeSimRoute.value.worker, label: 'Live dispatch', sim: true },
      geometry: { type: 'LineString', coordinates: [activeSimRoute.value.from, activeSimRoute.value.to] },
    })
  }
  return { type: 'FeatureCollection', features }
}

function applyRealisticDaylightTheme() {
  if (!map) return
  // Keep OpenFreeMap's natural liberty basemap colors (warm stone ground, real parks, natural water, clear streets)
  try {
    map.setLight({
      anchor: 'map',
      color: '#fff8ec',
      intensity: 0.42,
      position: [1.5, 210, 38],
    })
  } catch { /* ignore */ }

  try {
    map.setFog({
      color: 'rgb(232, 237, 242)',
      'high-color': 'rgb(196, 214, 232)',
      'horizon-blend': 0.12,
    })
  } catch { /* ignore */ }
}

function updateLightingForForecast() {
  if (!map || !mapReady.value) return
  // Subtle natural sun progression: morning -> afternoon -> golden hour
  const t = forecastHours.value / 12
  try {
    map.setLight({
      anchor: 'map',
      color: t > 0.65 ? '#ffe3bd' : t > 0.35 ? '#fffaf0' : '#f4f8ff',
      intensity: 0.45 + (1 - Math.abs(t - 0.4)) * 0.1,
      position: [1.5, 190 + t * 95, 42 - t * 14],
    })
  } catch { /* ignore */ }
}

function add3DBuildings() {
  if (!map || map.getLayer('ecogrid-3d-buildings')) return
  const style = map.getStyle()
  if (!style || !style.sources) return
  const vectorSource = Object.keys(style.sources).find(k => style.sources[k].type === 'vector')
  if (!vectorSource) return

  // Insert below labels so street & neighborhood names stay crisp on top of buildings
  const labelLayerId = style.layers?.find(l => l.type === 'symbol' && l.layout?.['text-field'])?.id

  try {
    map.addLayer({
      id: 'ecogrid-3d-buildings',
      source: vectorSource,
      'source-layer': 'building',
      type: 'fill-extrusion',
      minzoom: 12,
      paint: {
        // Realistic architectural materials: limestone, warm concrete, cool slate, glass-blue high-rises
        'fill-extrusion-color': [
          'interpolate', ['linear'], ['coalesce', ['get', 'render_height'], ['get', 'height'], 10],
          0,  '#e6e2da',
          14, '#d8d4cc',
          28, '#c5cbd1',
          50, '#aeb9c4',
        ],
        'fill-extrusion-height': ['coalesce', ['get', 'render_height'], ['get', 'height'], 10],
        'fill-extrusion-base': ['coalesce', ['get', 'render_min_height'], ['get', 'min_height'], 0],
        'fill-extrusion-opacity': 0.92,
        'fill-extrusion-vertical-gradient': true,
      },
    }, labelLayerId)
  } catch { /* skip if style schema differs */ }
}

function clearMarkers() {
  workerMarkers.forEach(item => item.marker.remove())
  workerMarkers = []
  binLabelMarkers.forEach(m => m.remove())
  binLabelMarkers = []
}

function refreshMarkers() {
  clearMarkers()
  if (!map || !maplibregl) return

  for (const b of filteredBins.value) {
    if (b.latitude == null || b.longitude == null) continue
    const el = document.createElement('button')
    el.type = 'button'
    const c = binColor(b.projectedFill)
    el.className = 'px-1.5 py-0.5 rounded bg-white/95 border text-[10px] font-mono font-semibold shadow-sm whitespace-nowrap cursor-pointer hover:scale-105 transition-transform'
    el.style.borderColor = c
    el.style.color = c
    const statusSuffix = activeWorkBinId.value === b.binId ? ' · Cleaning' : ''
    el.textContent = `${Math.round(b.projectedFill)}%${statusSuffix}`
    el.addEventListener('click', (e) => {
      e.stopPropagation()
      stopTour()
      flyToBin(b)
    })
    const marker = new maplibregl.Marker({ element: el, offset: [0, -14] })
      .setLngLat([b.longitude, b.latitude])
      .addTo(map)
    binLabelMarkers.push(marker)
  }

  for (const w of props.workerLocations) {
    const tasks = props.complaints.filter(
      c => c.assignedWorker === w.username && c.status !== 'CLEANED' && c.status !== 'REJECTED'
        && c.latitude != null && c.longitude != null
    )
    const isSimWorker = activeSimRoute.value?.worker === w.username
    const badgeColor = isSimWorker
      ? (simPhaseLabel.value === 'CLEANING' ? '#d49027' : '#2563eb')
      : '#2e7d5b'
    const statusTxt = isSimWorker
      ? (simPhaseLabel.value === 'CLEANING' ? ' · Cleaning' : ' · En route')
      : ''

    const el = document.createElement('div')
    el.className = 'flex items-center gap-1.5 px-2.5 py-0.5 rounded-full bg-white/95 text-[10px] font-mono text-slate-900 shadow-md whitespace-nowrap'
    el.style.border = `1.5px solid ${badgeColor}`
    el.innerHTML = `<span style="width:6px;height:6px;border-radius:9999px;background:${badgeColor};display:inline-block;"></span><span>${w.displayName || w.username}${statusTxt}</span>`

    const marker = new maplibregl.Marker({ element: el })
      .setLngLat([w.longitude, w.latitude])
      .addTo(map)

    const waypoints = [[w.longitude, w.latitude], ...tasks.map(t => [t.longitude, t.latitude])]
    workerMarkers.push({ username: w.username, marker, waypoints, phase: Math.random() })
  }
}

function syncSources() {
  if (!map || !mapReady.value) return
  map.getSource('ecogrid-heatmap')?.setData(buildHeatGeoJson())
  map.getSource('ecogrid-bin-shells')?.setData(buildShellGeoJson())
  map.getSource('ecogrid-bins')?.setData(buildCoreGeoJson())
  map.getSource('ecogrid-category-halos')?.setData(buildCategoryHalosGeoJson())
  map.getSource('ecogrid-critical-points')?.setData(buildCriticalPointsGeoJson())
  map.getSource('ecogrid-active-work')?.setData(buildActiveWorkGeoJson())
  map.getSource('ecogrid-burst')?.setData(buildBurstGeoJson())
  map.getSource('ecogrid-visit-order')?.setData(buildVisitOrderGeoJson())
  refreshMarkers()
  updateLightingForForecast()
}

function startUnifiedAnimationLoop() {
  if (!map) return
  const start = performance.now()

  const tick = (now) => {
    if (!map || !mapReady.value) return
    const elapsed = now - start

    if (!reducedMotion && introProgress.value < 1) {
      const p = Math.min(1, elapsed / 1200)
      introProgress.value = 1 - Math.pow(1 - p, 3)
      map.getSource('ecogrid-bins')?.setData(buildCoreGeoJson())
    }

    if (!reducedMotion) {
      // Radar shockwave under critical bins
      if (map.getLayer('ecogrid-radar-ring')) {
        const radarP = (elapsed % 1800) / 1800
        map.setPaintProperty('ecogrid-radar-ring', 'circle-radius', 12 + radarP * 48)
        map.setPaintProperty('ecogrid-radar-ring', 'circle-opacity', (1 - radarP) * 0.85)
      }

      // Active cleaning gold work ring
      if (map.getLayer('ecogrid-active-work-ring') && activeWorkBinId.value) {
        const wp = (elapsed % 1100) / 1100
        map.setPaintProperty('ecogrid-active-work-ring', 'circle-radius', 16 + Math.sin(wp * Math.PI * 2) * 8)
        map.setPaintProperty('ecogrid-active-work-ring', 'circle-stroke-width', 3 + Math.cos(wp * Math.PI * 2) * 1.5)
      }

      // Emerald completion ripple burst
      if (map.getLayer('ecogrid-burst-ring') && burstBinId.value) {
        const bp = burstProgress.value
        map.setPaintProperty('ecogrid-burst-ring', 'circle-radius', 12 + bp * 72)
        map.setPaintProperty('ecogrid-burst-ring', 'circle-opacity', Math.max(0, 1 - bp))
      }

      // Pulsing critical towers
      if (map.getLayer('ecogrid-bins-critical')) {
        const wave = 0.75 + 0.25 * ((Math.sin(elapsed / 360) + 1) / 2)
        map.setPaintProperty('ecogrid-bins-critical', 'fill-extrusion-opacity', wave)
      }

      // Move worker markers
      const tBase = (elapsed % 16000) / 16000
      for (const item of workerMarkers) {
        if (activeSimRoute.value && item.username === activeSimRoute.value.worker) {
          const { from, to, progress } = activeSimRoute.value
          item.marker.setLngLat([
            from[0] + (to[0] - from[0]) * progress,
            from[1] + (to[1] - from[1]) * progress,
          ])
          continue
        }
        if (item.waypoints.length < 2) continue
        const p = (tBase + item.phase) % 1
        const segTotal = item.waypoints.length - 1
        const scaled = (p <= 0.5 ? p * 2 : (1 - p) * 2) * segTotal
        const idx = Math.min(segTotal - 1, Math.floor(scaled))
        const frac = scaled - idx
        const a = item.waypoints[idx]
        const b = item.waypoints[idx + 1]
        item.marker.setLngLat([a[0] + (b[0] - a[0]) * frac, a[1] + (b[1] - a[1]) * frac])
      }

      // Moving dispatch light-pulses along routes
      const routes = buildActiveRoutes()
      const pulseFeatures = []
      for (let rIdx = 0; rIdx < routes.length; rIdx++) {
        const coords = routes[rIdx].coords
        if (coords.length < 2) continue
        const rp = ((elapsed / 2600) + rIdx * 0.33) % 1
        const segTotal = coords.length - 1
        const scaled = rp * segTotal
        const idx = Math.min(segTotal - 1, Math.floor(scaled))
        const frac = scaled - idx
        const a = coords[idx]
        const b = coords[idx + 1]
        pulseFeatures.push({
          type: 'Feature',
          properties: { color: '#38bdf8' },
          geometry: { type: 'Point', coordinates: [a[0] + (b[0] - a[0]) * frac, a[1] + (b[1] - a[1]) * frac] },
        })
      }
      if (activeSimRoute.value) {
        const { from, to, progress } = activeSimRoute.value
        pulseFeatures.push({
          type: 'Feature',
          properties: { color: '#fbbf24' },
          geometry: { type: 'Point', coordinates: [from[0] + (to[0] - from[0]) * progress, from[1] + (to[1] - from[1]) * progress] },
        })
      }
      map.getSource('ecogrid-dispatch-pulses')?.setData({ type: 'FeatureCollection', features: pulseFeatures })
    }

    animFrameId = requestAnimationFrame(tick)
  }

  animFrameId = requestAnimationFrame(tick)
}

function sleep(ms) {
  return new Promise(resolve => setTimeout(resolve, ms))
}

function stopLiveDemo() {
  demoCancelled = true
  demoRunning.value = false
  activeWorkBinId.value = null
  activeSimRoute.value = null
  simPhaseLabel.value = ''
  burstBinId.value = null
  syncSources()
}

// One-click animated work simulation: Alert -> Dispatch -> Drive -> Clean -> Shrink + +10 Green Points!
async function runLiveDemo() {
  if (demoRunning.value) {
    stopLiveDemo()
    return
  }
  if (props.bins.length === 0) return

  stopTour()
  stopOrbit()
  demoCancelled = false
  demoRunning.value = true

  let stepIdx = 0
  while (!demoCancelled && props.bins.length > 0) {
    const bin = props.bins[stepIdx % props.bins.length]
    const worker = props.workerLocations[stepIdx % Math.max(1, props.workerLocations.length)] || {
      username: 'worker1',
      displayName: 'Arjun Crew 1',
      longitude: bin.longitude - 0.018,
      latitude: bin.latitude - 0.014,
    }
    stepIdx++

    // 1. ALERT — overflow spike
    simPhaseLabel.value = 'ALERT'
    simBinOverrides.value = { ...simBinOverrides.value, [bin.binId]: 95 }
    pushFeed('#ff4d6d', `${bin.binName} · Overflow alert (95% ${bin.wasteType})`)
    selectedBin.value = { ...bin, projectedFill: 95 }
    syncSources()
    if (!reducedMotion && map) {
      map.flyTo({ center: [bin.longitude, bin.latitude], zoom: 14.3, pitch: 62, bearing: (stepIdx * 28) % 360 - 180, duration: 1100 })
    }
    await sleep(reducedMotion ? 900 : 1400)
    if (demoCancelled) break

    // 2. DISPATCH & DRIVE — worker glides along visit-order line
    simPhaseLabel.value = 'EN_ROUTE'
    pushFeed('#22d3ee', `${worker.displayName || worker.username} dispatched to ${bin.binName}`)
    const from = [worker.longitude, worker.latitude]
    const to = [bin.longitude, bin.latitude]
    activeSimRoute.value = { worker: worker.username, from, to, progress: 0 }
    syncSources()

    const driveSteps = reducedMotion ? 1 : 22
    for (let s = 1; s <= driveSteps; s++) {
      if (demoCancelled) break
      activeSimRoute.value = { worker: worker.username, from, to, progress: s / driveSteps }
      map?.getSource('ecogrid-visit-order')?.setData(buildVisitOrderGeoJson())
      await sleep(reducedMotion ? 400 : 90)
    }
    if (demoCancelled) break

    // 3. CLEANING — gold work ring pulses around bin
    simPhaseLabel.value = 'CLEANING'
    activeWorkBinId.value = bin.binId
    pushFeed('#fbbf24', `Cleaning ${bin.binName} · Verifying photo proof...`)
    syncSources()
    await sleep(reducedMotion ? 800 : 1800)
    if (demoCancelled) break

    // 4. CLEANED — shrink tower smoothly to 0%, fire emerald burst, award +10 Green Points
    simPhaseLabel.value = 'CLEANED'
    activeWorkBinId.value = null
    activeSimRoute.value = null
    burstBinId.value = bin.binId
    burstProgress.value = 0

    const shrinkSteps = reducedMotion ? 1 : 14
    for (let k = 1; k <= shrinkSteps; k++) {
      if (demoCancelled) break
      const p = k / shrinkSteps
      const nextFill = Math.round(95 * (1 - p))
      simBinOverrides.value = { ...simBinOverrides.value, [bin.binId]: nextFill }
      burstProgress.value = p
      map?.getSource('ecogrid-bins')?.setData(buildCoreGeoJson())
      map?.getSource('ecogrid-burst')?.setData(buildBurstGeoJson())
      await sleep(reducedMotion ? 300 : 75)
    }
    if (demoCancelled) break

    simBinOverrides.value = { ...simBinOverrides.value, [bin.binId]: 0 }
    simCleanedCount.value++
    simPointsAwarded.value += 10
    pushFeed('#10f0a0', `Cleaned ${bin.binName} · +10 Green Points awarded!`)
    syncSources()
    await sleep(reducedMotion ? 900 : 1500)
    burstBinId.value = null
  }
}

function jumpToZone(zone) {
  stopTour()
  stopOrbit()
  if (!map) return
  const opts = { center: zone.center, zoom: zone.zoom, pitch: zone.pitch, bearing: zone.bearing }
  if (reducedMotion) map.jumpTo(opts)
  else map.flyTo({ ...opts, duration: 1500, essential: true })
}

function flyToBin(bin) {
  selectedBin.value = bin
  selectedWorker.value = ''
  if (!map || bin.latitude == null || bin.longitude == null) return
  const opts = { center: [bin.longitude, bin.latitude], zoom: 15.1, pitch: 64, bearing: map.getBearing() + 24 }
  if (reducedMotion) map.jumpTo(opts)
  else map.flyTo({ ...opts, duration: 1400, essential: true })
}

function stopTour() {
  touring.value = false
  if (tourTimer) { clearTimeout(tourTimer); tourTimer = null }
}

function stopOrbit() {
  orbiting.value = false
  if (orbitTimer) { clearInterval(orbitTimer); orbitTimer = null }
}

function toggleOrbit() {
  if (orbiting.value) { stopOrbit(); return }
  if (reducedMotion || !map) return
  stopTour()
  orbiting.value = true
  orbitTimer = setInterval(() => {
    if (!map || !orbiting.value) return
    map.easeTo({ bearing: map.getBearing() + 0.6, duration: 60, easing: t => t })
  }, 60)
}

function runTourStep() {
  if (!touring.value || urgentBins.value.length === 0) { stopTour(); return }
  const bin = urgentBins.value[tourIndex % urgentBins.value.length]
  tourIndex++
  flyToBin(bin)
  tourTimer = setTimeout(runTourStep, reducedMotion ? 2400 : 4600)
}

function toggleTour() {
  if (touring.value) { stopTour() }
  else {
    stopOrbit()
    stopLiveDemo()
    tourIndex = 0
    touring.value = true
    runTourStep()
  }
}

function toggleForecastPlay() {
  if (forecastPlaying.value) {
    forecastPlaying.value = false
    if (forecastTimer) { clearInterval(forecastTimer); forecastTimer = null }
    return
  }
  if (forecastHours.value >= 12) forecastHours.value = 0
  forecastPlaying.value = true
  forecastTimer = setInterval(() => {
    if (forecastHours.value >= 12) {
      forecastPlaying.value = false
      clearInterval(forecastTimer)
      forecastTimer = null
      return
    }
    forecastHours.value = Math.min(12, Math.round((forecastHours.value + 0.5) * 10) / 10)
  }, 350)
}

function triggerSurge() {
  const candidate = projectedBins.value.find(b => b.currentFill < 85) || projectedBins.value[0]
  if (!candidate) return
  delete simBinOverrides.value[candidate.binId]
  emit('simulate-surge', candidate)
  pushFeed('#ff4d6d', `Surge injected on ${candidate.binName} (94% full)`)
  flyToBin(candidate)
}

function assignFromPopup() {
  if (!selectedBin.value || !selectedWorker.value) return
  emit('assign-worker', { bin: selectedBin.value, workerName: selectedWorker.value })
  pushFeed('#22d3ee', `Assigned ${selectedWorker.value} to ${selectedBin.value.binName}`)
  selectedWorker.value = ''
}

watch(() => [props.bins, props.complaints, props.workerLocations, forecastHours.value, filterMode.value], syncSources, { deep: true })

onMounted(async () => {
  reducedMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches || false
  if (reducedMotion) introProgress.value = 1

  if (!hasWebGL()) {
    webglSupported.value = false
    return
  }

  try {
    const [mod, workerMod] = await Promise.all([
      import('maplibre-gl'),
      import('maplibre-gl/dist/maplibre-gl-worker.mjs?url'),
    ])
    await import('maplibre-gl/dist/maplibre-gl.css')
    maplibregl = mod.default || mod
    if (maplibregl.setWorkerUrl && workerMod?.default) {
      maplibregl.setWorkerUrl(workerMod.default)
    }

    map = new maplibregl.Map({
      container: mapContainer.value,
      style: 'https://tiles.openfreemap.org/styles/liberty',
      center: [77.610, 12.960],
      zoom: 11.9,
      pitch: 58,
      bearing: -18,
      antialias: true,
      dragRotate: true,
      touchPitch: true,
      attributionControl: true,
    })

    map.addControl(new maplibregl.NavigationControl({ visualizePitch: true }), 'top-right')

    const cancelOnUserTouch = () => {
      if (touring.value) stopTour()
      if (orbiting.value) stopOrbit()
      if (demoRunning.value) stopLiveDemo()
    }
    map.on('dragstart', cancelOnUserTouch)
    map.on('zoomstart', cancelOnUserTouch)
    map.on('mousedown', cancelOnUserTouch)
    map.on('touchstart', cancelOnUserTouch)
    map.on('wheel', cancelOnUserTouch)

    map.on('load', () => {
      applyRealisticDaylightTheme()
      add3DBuildings()

      map.addSource('ecogrid-heatmap',         { type: 'geojson', data: buildHeatGeoJson() })
      map.addSource('ecogrid-bin-shells',      { type: 'geojson', data: buildShellGeoJson() })
      map.addSource('ecogrid-bins',            { type: 'geojson', data: buildCoreGeoJson() })
      map.addSource('ecogrid-category-halos',  { type: 'geojson', data: buildCategoryHalosGeoJson() })
      map.addSource('ecogrid-critical-points', { type: 'geojson', data: buildCriticalPointsGeoJson() })
      map.addSource('ecogrid-active-work',     { type: 'geojson', data: buildActiveWorkGeoJson() })
      map.addSource('ecogrid-burst',           { type: 'geojson', data: buildBurstGeoJson() })
      map.addSource('ecogrid-visit-order',     { type: 'geojson', data: buildVisitOrderGeoJson() })
      map.addSource('ecogrid-dispatch-pulses', { type: 'geojson', data: { type: 'FeatureCollection', features: [] } })

      // Subtle warm ground heatmap for complaint density (no neon glow)
      map.addLayer({
        id: 'ecogrid-heatmap-layer',
        type: 'heatmap',
        source: 'ecogrid-heatmap',
        paint: {
          'heatmap-weight': ['get', 'weight'],
          'heatmap-intensity': 0.85,
          'heatmap-radius': 40,
          'heatmap-opacity': 0.28,
          'heatmap-color': [
            'interpolate', ['linear'], ['heatmap-density'],
            0,   'rgba(255, 255, 255, 0)',
            0.35,'rgba(180, 210, 195, 0.3)',
            0.7, 'rgba(212, 144, 39, 0.45)',
            1,   'rgba(201, 64, 64, 0.6)',
          ],
        },
      })

      // Waste-type subtle base ring
      map.addLayer({
        id: 'ecogrid-category-halo-layer',
        type: 'circle',
        source: 'ecogrid-category-halos',
        paint: {
          'circle-radius': 14,
          'circle-color': 'rgba(0,0,0,0)',
          'circle-stroke-width': 2,
          'circle-stroke-color': ['get', 'color'],
          'circle-stroke-opacity': 0.7,
          'circle-pitch-alignment': 'map',
        },
      })

      // Expanding muted brick-red radar ring under critical bins
      map.addLayer({
        id: 'ecogrid-radar-ring',
        type: 'circle',
        source: 'ecogrid-critical-points',
        paint: {
          'circle-radius': 24,
          'circle-color': 'rgba(201, 64, 64, 0)',
          'circle-stroke-width': 2,
          'circle-stroke-color': '#c94040',
          'circle-stroke-opacity': 0.78,
          'circle-pitch-alignment': 'map',
        },
      })

      // Muted amber active cleaning work ring
      map.addLayer({
        id: 'ecogrid-active-work-ring',
        type: 'circle',
        source: 'ecogrid-active-work',
        paint: {
          'circle-radius': 20,
          'circle-color': 'rgba(212, 144, 39, 0.14)',
          'circle-stroke-width': 3,
          'circle-stroke-color': '#d49027',
          'circle-pitch-alignment': 'map',
        },
      })

      // Forest-green completion ripple burst
      map.addLayer({
        id: 'ecogrid-burst-ring',
        type: 'circle',
        source: 'ecogrid-burst',
        paint: {
          'circle-radius': 18,
          'circle-color': 'rgba(46, 158, 104, 0.16)',
          'circle-stroke-width': 3,
          'circle-stroke-color': '#2e9e68',
          'circle-pitch-alignment': 'map',
        },
      })

      // Subtle frosted capacity shell
      map.addLayer({
        id: 'ecogrid-bin-shells-layer',
        type: 'fill-extrusion',
        source: 'ecogrid-bin-shells',
        paint: {
          'fill-extrusion-color': '#64748b',
          'fill-extrusion-height': MAX_COLUMN_HEIGHT,
          'fill-extrusion-base': 0,
          'fill-extrusion-opacity': 0.18,
        },
      })

      // Inner realistic colored fill core
      map.addLayer({
        id: 'ecogrid-bins-layer',
        type: 'fill-extrusion',
        source: 'ecogrid-bins',
        filter: ['!', ['get', 'isCritical']],
        paint: {
          'fill-extrusion-color': ['get', 'color'],
          'fill-extrusion-height': ['get', 'height'],
          'fill-extrusion-base': 0,
          'fill-extrusion-opacity': 0.94,
          'fill-extrusion-vertical-gradient': true,
        },
      })

      // Critical brick-red inner core
      map.addLayer({
        id: 'ecogrid-bins-critical',
        type: 'fill-extrusion',
        source: 'ecogrid-bins',
        filter: ['get', 'isCritical'],
        paint: {
          'fill-extrusion-color': '#c94040',
          'fill-extrusion-height': ['get', 'height'],
          'fill-extrusion-base': 0,
          'fill-extrusion-opacity': 0.92,
          'fill-extrusion-vertical-gradient': true,
        },
      })

      // Visit-order lines
      map.addLayer({
        id: 'ecogrid-visit-order-line',
        type: 'line',
        source: 'ecogrid-visit-order',
        paint: {
          'line-color': ['case', ['get', 'sim'], '#d49027', '#2563eb'],
          'line-width': ['case', ['get', 'sim'], 3.2, 2.5],
          'line-dasharray': [2, 2],
          'line-opacity': 0.85,
        },
      })

      // Moving dispatch indicators along visit-order lines
      map.addLayer({
        id: 'ecogrid-dispatch-pulses-layer',
        type: 'circle',
        source: 'ecogrid-dispatch-pulses',
        paint: {
          'circle-radius': 5,
          'circle-color': ['get', 'color'],
          'circle-stroke-width': 2,
          'circle-stroke-color': '#ffffff',
          'circle-opacity': 0.95,
        },
      })

      const handleBinClick = (e) => {
        const feat = e.features?.[0]
        if (!feat) return
        stopTour()
        const match = projectedBins.value.find(b => b.binId === feat.properties.binId)
        if (match) flyToBin(match)
      }

      map.on('click', 'ecogrid-bins-layer', handleBinClick)
      map.on('click', 'ecogrid-bins-critical', handleBinClick)
      map.on('click', 'ecogrid-bin-shells-layer', handleBinClick)
      for (const lid of ['ecogrid-bins-layer', 'ecogrid-bins-critical', 'ecogrid-bin-shells-layer']) {
        map.on('mouseenter', lid, () => { map.getCanvas().style.cursor = 'pointer' })
        map.on('mouseleave', lid, () => { map.getCanvas().style.cursor = '' })
      }

      mapReady.value = true
      refreshMarkers()
      startUnifiedAnimationLoop()
    })

    map.on('error', () => {
      if (!mapReady.value) {
        loadError.value = 'Map tiles could not load (check network connection). Showing fallback data below.'
      }
    })
  } catch {
    webglSupported.value = false
  }
})

onUnmounted(() => {
  stopTour()
  stopOrbit()
  stopLiveDemo()
  clearMarkers()
  if (forecastTimer) clearInterval(forecastTimer)
  if (animFrameId) cancelAnimationFrame(animFrameId)
  if (map) {
    map.remove()
    map = null
  }
})
</script>

<template>
  <section class="bg-surface border border-hairline rounded-xl overflow-hidden">
    <!-- Top command toolbar -->
    <div class="px-5 py-4 border-b border-hairline flex flex-wrap items-center justify-between gap-3">
      <div>
        <div class="flex flex-wrap items-center gap-2">
          <h2 class="text-sm font-medium text-ink">3D city command map</h2>
          <span class="text-[11px] px-2 py-0.5 rounded border border-amber/30 bg-amber-muted text-amber font-medium">
            Simulated live ops
          </span>
          <span
            v-if="criticalCount > 0"
            class="text-[11px] px-2 py-0.5 rounded border border-danger/30 bg-danger-muted text-danger font-mono-tabular font-medium">
            {{ criticalCount }} overflow alert{{ criticalCount === 1 ? '' : 's' }}
          </span>
        </div>
        <p class="text-xs text-ink-muted mt-0.5">
          Drag to rotate · Realistic 3D buildings · Lines show <strong class="text-ink-secondary">visit order</strong>, not road directions
        </p>
      </div>

      <div class="flex flex-wrap items-center gap-2">
        <button
          v-if="webglSupported && bins.length > 0"
          @click="runLiveDemo"
          class="h-8 px-3 rounded-lg border text-xs font-medium inline-flex items-center gap-1.5 transition-colors"
          :class="demoRunning
            ? 'border-danger/50 bg-danger-muted text-danger'
            : 'border-sage/40 bg-sage-muted text-sage hover:border-sage/70'">
          <Square v-if="demoRunning" :size="12" :stroke-width="1.5" />
          <Sparkles v-else :size="13" :stroke-width="1.5" />
          <span>{{ demoRunning ? 'Stop live demo' : 'Run live demo' }}</span>
        </button>

        <button
          v-if="webglSupported"
          @click="filterMode = filterMode === 'ALL' ? 'CRITICAL' : 'ALL'"
          class="h-8 px-2.5 rounded-lg border text-xs font-medium transition-colors"
          :class="filterMode === 'CRITICAL'
            ? 'border-danger/40 bg-danger-muted text-danger'
            : 'border-hairline bg-surface-raised text-ink-secondary hover:text-ink'">
          {{ filterMode === 'CRITICAL' ? 'Critical only' : 'All bins' }}
        </button>

        <button
          v-if="webglSupported && bins.length > 0"
          @click="triggerSurge"
          title="Inject a simulated 94% overflow reading"
          class="h-8 px-2.5 rounded-lg border border-amber/35 bg-amber-muted text-amber hover:border-amber/70 text-xs font-medium inline-flex items-center gap-1.5 transition-colors">
          <Zap :size="13" :stroke-width="1.5" />
          <span>Surge</span>
        </button>

        <button
          v-if="webglSupported"
          @click="toggleOrbit"
          class="h-8 px-2.5 rounded-lg border text-xs font-medium inline-flex items-center gap-1.5 transition-colors"
          :class="orbiting
            ? 'border-sage/50 bg-sage-muted text-sage'
            : 'border-hairline bg-surface-raised text-ink-secondary hover:text-ink'">
          <Compass :size="13" :stroke-width="1.5" />
          <span>{{ orbiting ? 'Stop' : 'Orbit' }}</span>
        </button>

        <button
          v-if="webglSupported && urgentBins.length > 0"
          @click="toggleTour"
          class="h-8 px-3 rounded-lg border text-xs font-medium inline-flex items-center gap-1.5 transition-colors"
          :class="touring
            ? 'border-danger/40 bg-danger-muted text-danger'
            : 'border-hairline bg-ink text-canvas hover:bg-white'">
          <Square v-if="touring" :size="12" :stroke-width="1.5" />
          <Play v-else :size="12" :stroke-width="1.5" />
          <span>{{ touring ? 'Stop' : 'City tour' }}</span>
        </button>
      </div>
    </div>

    <!-- Zone quick-jump bar -->
    <div v-if="webglSupported" class="px-5 py-2 border-b border-hairline bg-surface-deep/60 flex items-center gap-2 overflow-x-auto">
      <span class="text-[11px] text-ink-muted shrink-0 mr-1">Zones</span>
      <button
        v-for="z in zones"
        :key="z.id"
        @click="jumpToZone(z)"
        class="h-6 px-2.5 rounded-md border border-hairline bg-surface text-[11px] text-ink-secondary hover:text-ink hover:border-sage/50 whitespace-nowrap transition-colors">
        {{ z.label }}
      </button>
    </div>

    <!-- WebGL Unavailable 2D Fallback List -->
    <div v-if="!webglSupported" class="p-5">
      <div class="mb-4 p-3 rounded-lg bg-amber-muted border border-amber/30 text-amber text-xs flex items-center gap-2">
        <AlertTriangle :size="15" :stroke-width="1.5" class="shrink-0" />
        <span>WebGL is unavailable on this device. Showing a 2D urgent bin list instead.</span>
      </div>
      <div class="space-y-2">
        <div
          v-for="b in urgentBins"
          :key="b.binId"
          class="flex flex-wrap items-center justify-between gap-3 p-3.5 rounded-lg bg-surface-deep border border-hairline">
          <div>
            <div class="text-sm font-medium text-ink">{{ b.binName }}</div>
            <div class="text-xs text-ink-muted font-mono-tabular">
              {{ b.wasteType }} · {{ b.projectedFill }}% · {{ b.predictionLabel }}
            </div>
          </div>
          <span
            class="text-xs font-medium px-2 py-0.5 rounded border font-mono-tabular"
            :class="b.projectedFill > 80 ? 'text-danger border-danger/30 bg-danger-muted' : b.projectedFill >= 50 ? 'text-amber border-amber/30 bg-amber-muted' : 'text-sage border-sage/30 bg-sage-muted'">
            {{ b.projectedFill }}%
          </span>
        </div>
      </div>
    </div>

    <!-- Interactive 3D Map -->
    <div v-else class="relative">
      <div v-if="loadError" class="px-5 py-2 bg-amber-muted text-amber text-xs border-b border-amber/20">
        {{ loadError }}
      </div>

      <div ref="mapContainer" class="w-full h-[460px] sm:h-[540px] bg-[#e8edf2]"></div>

      <!-- Floating live KPI mini-HUD (top-right, clear of nav controls) -->
      <div class="hidden md:flex absolute top-3 right-14 gap-2 pointer-events-none">
        <div class="bg-surface/92 border border-hairline-strong rounded-lg px-3 py-1.5 backdrop-blur-md">
          <div class="text-[10px] text-ink-muted">Cleaned</div>
          <div class="text-sm font-mono-tabular font-medium text-sage">{{ simCleanedCount }}</div>
        </div>
        <div class="bg-surface/92 border border-hairline-strong rounded-lg px-3 py-1.5 backdrop-blur-md">
          <div class="text-[10px] text-ink-muted">Crews</div>
          <div class="text-sm font-mono-tabular font-medium text-ink">{{ workerLocations.length }}</div>
        </div>
        <div class="bg-surface/92 border border-hairline-strong rounded-lg px-3 py-1.5 backdrop-blur-md">
          <div class="text-[10px] text-ink-muted">Green Pts</div>
          <div class="text-sm font-mono-tabular font-medium text-amber">+{{ simPointsAwarded }}</div>
        </div>
      </div>

      <!-- Live activity ticker (bottom-left) -->
      <div class="hidden sm:block absolute bottom-16 left-3 w-72 bg-surface/92 border border-hairline-strong rounded-lg px-3 py-2 text-[11px] space-y-1.5 backdrop-blur-md pointer-events-none">
        <div v-for="item in activityFeed" :key="item.id" class="flex items-center gap-2 text-ink-secondary">
          <span class="w-1.5 h-1.5 rounded-full shrink-0" :style="{ backgroundColor: item.color }"></span>
          <span class="truncate">{{ item.text }}</span>
        </div>
      </div>

      <!-- 4D Forecast Time-Lapse Scrubber -->
      <div class="absolute bottom-8 left-1/2 -translate-x-1/2 w-[calc(100%-24px)] max-w-md bg-surface/94 border border-hairline-strong rounded-full px-3.5 py-2 flex items-center gap-3 backdrop-blur-md shadow-xl">
        <button
          @click="toggleForecastPlay"
          :aria-label="forecastPlaying ? 'Pause forecast' : 'Play forecast'"
          class="w-7 h-7 rounded-full bg-ink text-canvas inline-flex items-center justify-center shrink-0 hover:bg-white transition-colors">
          <Pause v-if="forecastPlaying" :size="12" :stroke-width="2" />
          <Play v-else :size="12" :stroke-width="2" />
        </button>

        <div class="flex-1 flex items-center gap-2">
          <Clock :size="13" :stroke-width="1.5" class="text-ink-muted shrink-0" />
          <input
            v-model.number="forecastHours"
            type="range"
            min="0"
            max="12"
            step="0.5"
            class="w-full accent-[#2e9e68] h-1 bg-surface-raised rounded-lg cursor-pointer" />
        </div>

        <span class="text-xs font-mono-tabular text-sage w-12 text-right shrink-0">
          {{ forecastHours === 0 ? 'Now' : `+${forecastHours}h` }}
        </span>
      </div>

      <!-- Selected bin overlay card -->
      <div
        v-if="selectedBin"
        class="absolute top-3 left-3 w-[calc(100%-24px)] max-w-xs bg-surface/95 border border-hairline-strong rounded-xl p-4 shadow-2xl backdrop-blur-md">
        <div class="flex items-start justify-between gap-2 mb-2">
          <div>
            <div class="text-sm font-medium text-ink">{{ selectedBin.binName }}</div>
            <div class="text-[11px] font-mono-tabular mt-0.5" :style="{ color: wasteColor(selectedBin.wasteType) }">
              {{ selectedBin.binId }} · {{ selectedBin.wasteType }}
            </div>
          </div>
          <button @click="selectedBin = null" class="text-ink-muted hover:text-ink">
            <X :size="16" :stroke-width="1.5" />
          </button>
        </div>

        <div class="grid grid-cols-2 gap-2 my-3 text-xs">
          <div class="bg-surface-deep border border-hairline rounded-lg p-2">
            <div class="text-[10px] text-ink-muted">Fill level {{ forecastHours > 0 ? `(+${forecastHours}h)` : '' }}</div>
            <div class="text-sm font-mono-tabular font-medium mt-0.5" :style="{ color: binColor(projectedFill(selectedBin)) }">
              {{ projectedFill(selectedBin) }}%
            </div>
          </div>
          <div class="bg-surface-deep border border-hairline rounded-lg p-2">
            <div class="text-[10px] text-ink-muted">Predicted full</div>
            <div class="text-xs font-mono-tabular text-ink mt-0.5">{{ selectedBin.predictionLabel }}</div>
          </div>
        </div>

        <div class="flex gap-2">
          <select
            v-model="selectedWorker"
            class="flex-1 h-8 bg-surface-deep border border-hairline text-ink text-xs rounded-lg px-2 focus:outline-none focus:border-sage">
            <option value="">Select worker...</option>
            <option v-for="w in workers" :key="w.id" :value="w.username">{{ w.username }}</option>
          </select>
          <button
            @click="assignFromPopup"
            :disabled="!selectedWorker"
            class="h-8 px-3 rounded-lg bg-ink hover:bg-white disabled:opacity-40 text-canvas text-xs font-medium inline-flex items-center gap-1 whitespace-nowrap">
            <Navigation :size="12" :stroke-width="1.5" />
            <span>Assign</span>
          </button>
        </div>
      </div>
    </div>
  </section>
</template>
