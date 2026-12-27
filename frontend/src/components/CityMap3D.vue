<script setup>
import { ref, computed, onMounted, onUnmounted, watch } from 'vue'
import { Play, Square, X, AlertTriangle, Navigation } from 'lucide-vue-next'

const props = defineProps({
  bins:            { type: Array, default: () => [] },
  complaints:      { type: Array, default: () => [] },
  workers:         { type: Array, default: () => [] },
  workerLocations: { type: Array, default: () => [] },
})

const emit = defineEmits(['assign-worker'])

const mapContainer   = ref(null)
const webglSupported = ref(true)
const mapReady       = ref(false)
const loadError      = ref('')
const selectedBin    = ref(null)
const selectedWorker = ref('')
const touring        = ref(false)

let map            = null
let maplibregl     = null
let pulseFrameId   = null
let workerAnimId   = null
let tourTimer      = null
let tourIndex      = 0
let workerMarkers  = []
let reducedMotion  = false

const urgentBins = computed(() => {
  return [...props.bins].sort((a, b) => {
    if (a.overflowSoon !== b.overflowSoon) return a.overflowSoon ? -1 : 1
    return (b.currentFill || 0) - (a.currentFill || 0)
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
  if (fill > 80) return '#ef4444'
  if (fill >= 50) return '#e5a93c'
  return '#34d399'
}

// Convert a bin point into a small square polygon so it extrudes as a 3D column
function binToPolygonFeature(bin) {
  const half = 0.0014 // ~150m radius column for crisp city-scale readability
  const lng = bin.longitude
  const lat = bin.latitude
  const fill = Number(bin.currentFill || 0)
  const height = Math.max(25, fill * 4.5) // 100% -> ~450m column
  const color = binColor(fill)

  return {
    type: 'Feature',
    properties: {
      binId:           bin.binId,
      binName:         bin.binName,
      wasteType:       bin.wasteType,
      currentFill:     fill,
      predictionLabel: bin.predictionLabel,
      overflowSoon:    !!bin.overflowSoon,
      height,
      color,
      isCritical:      fill > 80,
    },
    geometry: {
      type: 'Polygon',
      coordinates: [[
        [lng - half, lat - half],
        [lng + half, lat - half],
        [lng + half, lat + half],
        [lng - half, lat + half],
        [lng - half, lat - half],
      ]],
    },
  }
}

function buildBinsGeoJson() {
  return {
    type: 'FeatureCollection',
    features: props.bins
      .filter(b => b.latitude != null && b.longitude != null)
      .map(binToPolygonFeature),
  }
}

function buildVisitOrderGeoJson() {
  const features = []
  for (const w of props.workerLocations) {
    const assigned = props.complaints.filter(
      c => c.assignedWorker === w.username && c.status !== 'CLEANED' && c.status !== 'REJECTED'
        && c.latitude != null && c.longitude != null
    )
    if (assigned.length === 0) continue

    const coords = [[w.longitude, w.latitude], ...assigned.map(c => [c.longitude, c.latitude])]
    features.push({
      type: 'Feature',
      properties: {
        worker: w.username,
        label: `Visit order: ${w.displayName || w.username}`,
      },
      geometry: {
        type: 'LineString',
        coordinates: coords,
      },
    })
  }
  return { type: 'FeatureCollection', features }
}

function add3DBuildings() {
  if (!map || map.getLayer('ecogrid-3d-buildings')) return
  const style = map.getStyle()
  if (!style || !style.sources) return

  // OpenFreeMap liberty uses 'openmaptiles' vector source with 'building' source-layer
  const vectorSource = Object.keys(style.sources).find(k => style.sources[k].type === 'vector')
  if (!vectorSource) return

  try {
    map.addLayer({
      id: 'ecogrid-3d-buildings',
      source: vectorSource,
      'source-layer': 'building',
      type: 'fill-extrusion',
      minzoom: 12,
      paint: {
        'fill-extrusion-color': '#27302d',
        'fill-extrusion-height': ['coalesce', ['get', 'render_height'], ['get', 'height'], 12],
        'fill-extrusion-base': ['coalesce', ['get', 'render_min_height'], ['get', 'min_height'], 0],
        'fill-extrusion-opacity': 0.55,
      },
    })
  } catch {
    // Skip safely if the remote style schema changes
  }
}

function syncSourcesAndMarkers() {
  if (!map || !mapReady.value || !maplibregl) return

  const binSrc = map.getSource('ecogrid-bins')
  if (binSrc) binSrc.setData(buildBinsGeoJson())

  const routeSrc = map.getSource('ecogrid-visit-order')
  if (routeSrc) routeSrc.setData(buildVisitOrderGeoJson())

  refreshWorkerMarkers()
}

function clearWorkerMarkers() {
  if (workerAnimId) {
    cancelAnimationFrame(workerAnimId)
    workerAnimId = null
  }
  workerMarkers.forEach(item => item.marker.remove())
  workerMarkers = []
}

function refreshWorkerMarkers() {
  clearWorkerMarkers()
  if (!map || !maplibregl) return

  for (const w of props.workerLocations) {
    const tasks = props.complaints.filter(
      c => c.assignedWorker === w.username && c.status !== 'CLEANED' && c.status !== 'REJECTED'
        && c.latitude != null && c.longitude != null
    )

    const el = document.createElement('div')
    el.className = 'flex items-center gap-1.5 px-2 py-1 rounded-full bg-[#111413]/95 border border-[#60a5fa] text-[10px] font-mono text-[#edf1ee] shadow-lg whitespace-nowrap'
    el.innerHTML = `<span style="width:6px;height:6px;border-radius:9999px;background:#60a5fa;display:inline-block;"></span><span>${w.displayName || w.username}</span>`

    const marker = new maplibregl.Marker({ element: el })
      .setLngLat([w.longitude, w.latitude])
      .addTo(map)

    const waypoints = [[w.longitude, w.latitude], ...tasks.map(t => [t.longitude, t.latitude])]
    workerMarkers.push({ marker, waypoints, phase: Math.random() })
  }

  if (!reducedMotion && workerMarkers.some(w => w.waypoints.length >= 2)) {
    const start = performance.now()
    const tick = (now) => {
      const tBase = ((now - start) % 18000) / 18000
      for (const item of workerMarkers) {
        if (item.waypoints.length < 2) continue
        const p = (tBase + item.phase) % 1
        // Smoothly interpolate back-and-forth along visit-order segments
        const segTotal = item.waypoints.length - 1
        const scaled = (p <= 0.5 ? p * 2 : (1 - p) * 2) * segTotal
        const idx = Math.min(segTotal - 1, Math.floor(scaled))
        const frac = scaled - idx
        const a = item.waypoints[idx]
        const b = item.waypoints[idx + 1]
        item.marker.setLngLat([
          a[0] + (b[0] - a[0]) * frac,
          a[1] + (b[1] - a[1]) * frac,
        ])
      }
      workerAnimId = requestAnimationFrame(tick)
    }
    workerAnimId = requestAnimationFrame(tick)
  }
}

function startPulseLoop() {
  if (reducedMotion || !map) return
  const start = performance.now()
  const animate = (now) => {
    if (!map || !map.getLayer('ecogrid-bins-critical')) return
    const wave = 0.62 + 0.34 * ((Math.sin((now - start) / 420) + 1) / 2)
    map.setPaintProperty('ecogrid-bins-critical', 'fill-extrusion-opacity', wave)
    pulseFrameId = requestAnimationFrame(animate)
  }
  pulseFrameId = requestAnimationFrame(animate)
}

function flyToBin(bin) {
  selectedBin.value = bin
  selectedWorker.value = ''
  if (!map || bin.latitude == null || bin.longitude == null) return
  const opts = {
    center: [bin.longitude, bin.latitude],
    zoom: 15,
    pitch: 60,
    bearing: -25,
  }
  if (reducedMotion) map.jumpTo(opts)
  else map.flyTo({ ...opts, duration: 1400, essential: true })
}

function stopTour() {
  touring.value = false
  if (tourTimer) {
    clearTimeout(tourTimer)
    tourTimer = null
  }
}

function runTourStep() {
  if (!touring.value || urgentBins.value.length === 0) {
    stopTour()
    return
  }
  const bin = urgentBins.value[tourIndex % urgentBins.value.length]
  tourIndex++
  flyToBin(bin)
  tourTimer = setTimeout(runTourStep, reducedMotion ? 2200 : 4200)
}

function toggleTour() {
  if (touring.value) {
    stopTour()
  } else {
    tourIndex = 0
    touring.value = true
    runTourStep()
  }
}

function assignFromPopup() {
  if (!selectedBin.value || !selectedWorker.value) return
  emit('assign-worker', { bin: selectedBin.value, workerName: selectedWorker.value })
  selectedWorker.value = ''
}

watch(() => [props.bins, props.complaints, props.workerLocations], syncSourcesAndMarkers, { deep: true })

onMounted(async () => {
  reducedMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches || false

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
      zoom: 12,
      pitch: 55,
      bearing: -18,
      antialias: true,
      dragRotate: true,
      touchPitch: true,
      attributionControl: true,
    })

    map.addControl(new maplibregl.NavigationControl({ visualizePitch: true }), 'top-right')

    // Stop city tour immediately on any user interaction
    const cancelOnUserTouch = () => {
      if (touring.value) stopTour()
    }
    map.on('dragstart', cancelOnUserTouch)
    map.on('zoomstart', cancelOnUserTouch)
    map.on('mousedown', cancelOnUserTouch)
    map.on('touchstart', cancelOnUserTouch)
    map.on('wheel', cancelOnUserTouch)

    map.on('load', () => {
      add3DBuildings()

      map.addSource('ecogrid-bins', {
        type: 'geojson',
        data: buildBinsGeoJson(),
      })

      map.addSource('ecogrid-visit-order', {
        type: 'geojson',
        data: buildVisitOrderGeoJson(),
      })

      // Non-critical bins (< 80%)
      map.addLayer({
        id: 'ecogrid-bins-layer',
        type: 'fill-extrusion',
        source: 'ecogrid-bins',
        filter: ['!', ['get', 'isCritical']],
        paint: {
          'fill-extrusion-color': ['get', 'color'],
          'fill-extrusion-height': ['get', 'height'],
          'fill-extrusion-base': 0,
          'fill-extrusion-opacity': 0.9,
        },
      })

      // Critical red bins (> 80%) — gently pulse opacity
      map.addLayer({
        id: 'ecogrid-bins-critical',
        type: 'fill-extrusion',
        source: 'ecogrid-bins',
        filter: ['get', 'isCritical'],
        paint: {
          'fill-extrusion-color': '#ef4444',
          'fill-extrusion-height': ['get', 'height'],
          'fill-extrusion-base': 0,
          'fill-extrusion-opacity': 0.88,
        },
      })

      // Worker visit-order lines (not road directions)
      map.addLayer({
        id: 'ecogrid-visit-order-line',
        type: 'line',
        source: 'ecogrid-visit-order',
        paint: {
          'line-color': '#60a5fa',
          'line-width': 2.5,
          'line-dasharray': [2, 2],
          'line-opacity': 0.85,
        },
      })

      const handleBinClick = (e) => {
        const feat = e.features?.[0]
        if (!feat) return
        stopTour()
        const match = props.bins.find(b => b.binId === feat.properties.binId)
        if (match) flyToBin(match)
      }

      map.on('click', 'ecogrid-bins-layer', handleBinClick)
      map.on('click', 'ecogrid-bins-critical', handleBinClick)
      map.on('mouseenter', 'ecogrid-bins-layer', () => { map.getCanvas().style.cursor = 'pointer' })
      map.on('mouseleave', 'ecogrid-bins-layer', () => { map.getCanvas().style.cursor = '' })
      map.on('mouseenter', 'ecogrid-bins-critical', () => { map.getCanvas().style.cursor = 'pointer' })
      map.on('mouseleave', 'ecogrid-bins-critical', () => { map.getCanvas().style.cursor = '' })

      mapReady.value = true
      refreshWorkerMarkers()
      startPulseLoop()
    })

    map.on('error', () => {
      // Keep rendering gracefully; only surface a banner if map never loaded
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
  clearWorkerMarkers()
  if (pulseFrameId) cancelAnimationFrame(pulseFrameId)
  if (map) {
    map.remove()
    map = null
  }
})
</script>

<template>
  <section class="bg-surface border border-hairline rounded-xl overflow-hidden">
    <!-- Toolbar -->
    <div class="px-5 py-4 border-b border-hairline flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2 class="text-sm font-medium text-ink">3D city map</h2>
        <p class="text-xs text-ink-muted mt-0.5">
          Drag to rotate · Height reflects fill level · Lines show <strong class="text-ink-secondary">visit order</strong>, not road directions
        </p>
      </div>

      <div class="flex flex-wrap items-center gap-2">
        <span class="text-[11px] px-2 py-0.5 rounded border border-amber/30 bg-amber-muted text-amber font-medium">
          Simulated bin data
        </span>
        <button
          v-if="webglSupported && urgentBins.length > 0"
          @click="toggleTour"
          class="h-8 px-3 rounded-lg border text-xs font-medium inline-flex items-center gap-1.5 transition-colors"
          :class="touring
            ? 'border-danger/40 bg-danger-muted text-danger'
            : 'border-hairline bg-surface-raised text-ink hover:border-sage/50'">
          <Square v-if="touring" :size="12" :stroke-width="1.5" />
          <Play v-else :size="12" :stroke-width="1.5" />
          <span>{{ touring ? 'Stop tour' : 'City tour' }}</span>
        </button>
      </div>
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
              {{ b.wasteType }} · {{ b.currentFill }}% · {{ b.predictionLabel }}
            </div>
          </div>
          <span
            class="text-xs font-medium px-2 py-0.5 rounded border font-mono-tabular"
            :class="b.currentFill > 80 ? 'text-danger border-danger/30 bg-danger-muted' : b.currentFill >= 50 ? 'text-amber border-amber/30 bg-amber-muted' : 'text-sage border-sage/30 bg-sage-muted'">
            {{ b.currentFill }}%
          </span>
        </div>
      </div>
    </div>

    <!-- Interactive 3D Map -->
    <div v-else class="relative">
      <div v-if="loadError" class="px-5 py-2 bg-amber-muted text-amber text-xs border-b border-amber/20">
        {{ loadError }}
      </div>

      <div ref="mapContainer" class="w-full h-[380px] sm:h-[460px] bg-surface-deep"></div>

      <!-- Compact legend -->
      <div class="absolute bottom-8 left-3 bg-surface/92 border border-hairline rounded-lg px-3 py-2 text-[11px] text-ink-secondary space-y-1 backdrop-blur-sm pointer-events-none">
        <div class="flex items-center gap-2"><span class="w-2.5 h-2.5 rounded-sm bg-sage inline-block"></span><span>&lt; 50% fill</span></div>
        <div class="flex items-center gap-2"><span class="w-2.5 h-2.5 rounded-sm bg-amber inline-block"></span><span>50–80% fill</span></div>
        <div class="flex items-center gap-2"><span class="w-2.5 h-2.5 rounded-sm bg-danger inline-block"></span><span>&gt; 80% fill (critical)</span></div>
        <div class="flex items-center gap-2 pt-1 border-t border-hairline"><span class="w-3 h-0.5 bg-slate-blue inline-block"></span><span>Worker visit order</span></div>
      </div>

      <!-- Selected bin overlay card -->
      <div
        v-if="selectedBin"
        class="absolute top-3 left-3 w-[calc(100%-24px)] max-w-xs bg-surface/95 border border-hairline-strong rounded-xl p-4 shadow-xl backdrop-blur-sm">
        <div class="flex items-start justify-between gap-2 mb-2">
          <div>
            <div class="text-sm font-medium text-ink">{{ selectedBin.binName }}</div>
            <div class="text-[11px] text-ink-muted font-mono-tabular">{{ selectedBin.binId }} · {{ selectedBin.wasteType }}</div>
          </div>
          <button @click="selectedBin = null" class="text-ink-muted hover:text-ink">
            <X :size="16" :stroke-width="1.5" />
          </button>
        </div>

        <div class="grid grid-cols-2 gap-2 my-3 text-xs">
          <div class="bg-surface-deep border border-hairline rounded-lg p-2">
            <div class="text-[10px] text-ink-muted">Fill level</div>
            <div class="text-sm font-mono-tabular font-medium mt-0.5" :style="{ color: binColor(selectedBin.currentFill) }">
              {{ selectedBin.currentFill }}%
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
            <span>Assign worker</span>
          </button>
        </div>
      </div>
    </div>
  </section>
</template>
