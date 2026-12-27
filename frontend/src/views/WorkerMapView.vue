<script setup>
import { ref, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft } from 'lucide-vue-next'
import NavBar from '../components/NavBar.vue'
import { API_BASE } from '../config.js'

const route     = useRoute()
const router    = useRouter()
const username  = route.params.username
const locations = ref([])
const loading   = ref(true)

onMounted(async () => {
  const res = await fetch(API_BASE + `/api/admin/worker/${username}/locations`, { credentials: 'include' })
  if (res.ok) locations.value = await res.json()
  loading.value = false

  const L = (await import('leaflet')).default
  await import('leaflet/dist/leaflet.css')

  delete L.Icon.Default.prototype._getIconUrl
  L.Icon.Default.mergeOptions({
    iconRetinaUrl: 'https://unpkg.com/leaflet@1.9.4/dist/images/marker-icon-2x.png',
    iconUrl:       'https://unpkg.com/leaflet@1.9.4/dist/images/marker-icon.png',
    shadowUrl:     'https://unpkg.com/leaflet@1.9.4/dist/images/marker-shadow.png',
  })

  if (locations.value.length === 0) {
    L.map('map').setView([12.9716, 77.5946], 11)
      .addLayer(L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png'))
    return
  }

  const latest = locations.value[0]
  const map = L.map('map').setView([latest.latitude, latest.longitude], 13)

  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
    attribution: '© OpenStreetMap'
  }).addTo(map)

  const coords = locations.value.map(l => [l.latitude, l.longitude])
  L.polyline(coords, { color: '#34d399', weight: 3, opacity: 0.9 }).addTo(map)

  locations.value.forEach((loc, i) => {
    const isLatest = i === 0
    const circle = L.circleMarker([loc.latitude, loc.longitude], {
      radius: isLatest ? 9 : 5,
      fillColor: isLatest ? '#34d399' : '#60a5fa',
      color: '#111413',
      weight: 2,
      fillOpacity: 1,
    }).addTo(map)
    circle.bindPopup(`<b>${isLatest ? 'Latest position' : 'Waypoint ' + (i + 1)}</b><br>${loc.timestamp || ''}`)
  })

  map.fitBounds(coords, { padding: [40, 40] })
})
</script>

<template>
  <div class="min-h-screen bg-canvas">
    <NavBar />

    <main class="max-w-6xl mx-auto px-6 py-8">
      <button
        @click="router.push('/admin')"
        class="inline-flex items-center gap-1.5 text-sm text-ink-secondary hover:text-ink transition-colors duration-150 mb-6">
        <ArrowLeft :size="15" :stroke-width="1.5" />
        <span>Back to dispatch</span>
      </button>

      <div class="mb-6 animate-enter">
        <h1 class="text-2xl sm:text-3xl font-medium tracking-tight text-ink">Route telemetry</h1>
        <p class="text-sm text-ink-secondary mt-1">
          Crew <span class="text-ink font-mono-tabular">{{ username }}</span> ·
          <span class="font-mono-tabular">{{ locations.length }}</span> recorded waypoints
        </p>
      </div>

      <div class="space-y-6 animate-enter-delay-1">
        <!-- Map -->
        <div class="bg-surface border border-hairline rounded-2xl overflow-hidden">
          <div v-if="loading" class="h-80 flex items-center justify-center text-sm text-ink-muted">
            Loading map...
          </div>
          <div v-else id="map" class="h-80 md:h-[440px]"></div>
        </div>

        <!-- Locations table -->
        <div class="bg-surface border border-hairline rounded-2xl overflow-hidden">
          <div class="px-5 py-4 border-b border-hairline flex items-center justify-between">
            <h2 class="text-sm font-medium text-ink">Waypoint log</h2>
            <span class="text-xs text-ink-muted font-mono-tabular">Newest first</span>
          </div>
          <div class="overflow-x-auto">
            <table class="w-full text-left border-collapse">
              <thead>
                <tr class="border-b border-hairline text-xs text-ink-muted bg-surface-deep/40">
                  <th class="px-5 py-3 font-medium">Stop</th>
                  <th class="px-5 py-3 font-medium">Latitude</th>
                  <th class="px-5 py-3 font-medium">Longitude</th>
                  <th class="px-5 py-3 font-medium">Timestamp</th>
                </tr>
              </thead>
              <tbody>
                <tr v-if="locations.length === 0">
                  <td colspan="4" class="px-5 py-10 text-center text-sm text-ink-muted">
                    No locations recorded yet
                  </td>
                </tr>
                <tr
                  v-for="(loc, i) in locations"
                  :key="loc.id"
                  class="border-b border-hairline last:border-b-0 hover:bg-surface-raised/50 transition-colors duration-150">
                  <td class="px-5 py-3.5 text-xs font-medium">
                    <span v-if="i === 0" class="inline-flex items-center gap-2 text-sage">
                      <span class="w-1.5 h-1.5 rounded-full bg-sage"></span>
                      <span>Latest</span>
                    </span>
                    <span v-else class="text-ink-muted font-mono-tabular">{{ i + 1 }}</span>
                  </td>
                  <td class="px-5 py-3.5 text-sm text-ink font-mono-tabular">{{ loc.latitude }}</td>
                  <td class="px-5 py-3.5 text-sm text-ink font-mono-tabular">{{ loc.longitude }}</td>
                  <td class="px-5 py-3.5 text-xs text-ink-secondary font-mono-tabular">{{ loc.timestamp }}</td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </main>
  </div>
</template>
