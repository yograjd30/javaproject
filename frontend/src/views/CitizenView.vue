<script setup>
import { ref, onMounted } from 'vue'
import { Crosshair, Send, CheckCircle2, AlertCircle, MapPin } from 'lucide-vue-next'
import { user } from '../composables/useUser.js'
import NavBar from '../components/NavBar.vue'
import { API_BASE } from '../config.js'

const name     = ref(user.email || '')
const location = ref('')
const issue    = ref('')
const lat      = ref(null)
const lng      = ref(null)
const success  = ref(false)
const error    = ref('')
const loading  = ref(false)

async function submit() {
  if (!name.value || !location.value || !issue.value) {
    error.value = 'Please fill in all fields'
    return
  }
  error.value  = ''
  loading.value = true

  const res = await fetch(API_BASE + '/api/complaints', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      userName: name.value,
      location: location.value,
      issue: issue.value,
      latitude:  lat.value,
      longitude: lng.value,
    }),
    credentials: 'include',
  })

  loading.value = false
  if (res.ok) {
    success.value = true
    name.value = user.email || ''
    location.value = ''
    issue.value = ''
  } else {
    error.value = 'Failed to submit complaint. Please try again.'
  }
}

function getLocation() {
  if (!navigator.geolocation) {
    error.value = 'Your browser does not support GPS location.'
    return
  }
  navigator.geolocation.getCurrentPosition(
    (pos) => {
      lat.value = pos.coords.latitude.toFixed(6)
      lng.value = pos.coords.longitude.toFixed(6)
      location.value = `GPS: ${lat.value}, ${lng.value}`
    },
    () => { error.value = 'Could not get your location. Please type it manually.' }
  )
}

let map = null
onMounted(async () => {
  const L = (await import('leaflet')).default
  await import('leaflet/dist/leaflet.css')

  delete L.Icon.Default.prototype._getIconUrl
  L.Icon.Default.mergeOptions({
    iconRetinaUrl: 'https://unpkg.com/leaflet@1.9.4/dist/images/marker-icon-2x.png',
    iconUrl:       'https://unpkg.com/leaflet@1.9.4/dist/images/marker-icon.png',
    shadowUrl:     'https://unpkg.com/leaflet@1.9.4/dist/images/marker-shadow.png',
  })

  map = L.map('map').setView([12.9716, 77.5946], 12)

  L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
    attribution: '© OpenStreetMap'
  }).addTo(map)

  let marker = null

  map.on('click', (e) => {
    lat.value = e.latlng.lat.toFixed(6)
    lng.value = e.latlng.lng.toFixed(6)
    location.value = `GPS: ${lat.value}, ${lng.value}`

    if (marker) marker.remove()
    marker = L.marker([e.latlng.lat, e.latlng.lng]).addTo(map)
  })
})
</script>

<template>
  <div class="min-h-screen bg-canvas">
    <NavBar />

    <main class="max-w-6xl mx-auto px-6 py-8">
      <div class="mb-8 animate-enter">
        <h1 class="text-2xl sm:text-3xl font-medium tracking-tight text-ink">Report a waste issue</h1>
        <p class="text-sm text-ink-secondary mt-1">
          Pin the location on the map or use GPS coordinates so a field crew can be dispatched
        </p>
      </div>

      <!-- Success banner -->
      <div
        v-if="success"
        class="mb-6 p-4 rounded-xl bg-sage-muted border border-sage/30 text-sage text-sm flex items-center justify-between gap-4 animate-enter">
        <div class="flex items-center gap-2.5">
          <CheckCircle2 :size="18" :stroke-width="1.5" />
          <span>Report submitted to the dispatch queue</span>
        </div>
        <button @click="success = false" class="text-xs text-ink underline underline-offset-4 hover:text-sage">
          Submit another
        </button>
      </div>

      <div class="grid grid-cols-1 lg:grid-cols-12 gap-6 animate-enter-delay-1">
        <!-- Form panel -->
        <div class="lg:col-span-5 bg-surface border border-hairline rounded-2xl p-6">
          <h2 class="text-base font-medium text-ink mb-5">Issue details</h2>

          <div
            v-if="error"
            class="mb-5 p-3 rounded-lg bg-danger-muted border border-danger/30 text-danger text-sm flex items-center gap-2">
            <AlertCircle :size="16" :stroke-width="1.5" />
            <span>{{ error }}</span>
          </div>

          <div class="space-y-4">
            <div>
              <label class="text-xs text-ink-secondary mb-1.5 block">Reporter name</label>
              <input
                v-model="name"
                type="text"
                placeholder="Full name"
                class="w-full h-10 bg-surface-deep border border-hairline text-ink text-sm rounded-lg px-3.5 focus:outline-none focus:border-sage placeholder-ink-muted transition-colors duration-150" />
            </div>

            <div>
              <label class="text-xs text-ink-secondary mb-1.5 block">Location</label>
              <div class="flex gap-2">
                <input
                  v-model="location"
                  type="text"
                  placeholder="Address or click map"
                  class="flex-1 h-10 bg-surface-deep border border-hairline text-ink text-sm font-mono-tabular rounded-lg px-3.5 focus:outline-none focus:border-sage placeholder-ink-muted transition-colors duration-150" />
                <button
                  @click="getLocation"
                  title="Use current GPS location"
                  class="h-10 w-10 inline-flex items-center justify-center bg-surface-raised border border-hairline hover:border-sage/50 text-ink-secondary hover:text-sage rounded-lg transition-colors duration-150 active:scale-[0.98]">
                  <Crosshair :size="16" :stroke-width="1.5" />
                </button>
              </div>
            </div>

            <div>
              <label class="text-xs text-ink-secondary mb-1.5 block">Description</label>
              <textarea
                v-model="issue"
                rows="4"
                placeholder="Overflowing bin near the park gate"
                class="w-full bg-surface-deep border border-hairline text-ink text-sm rounded-lg p-3.5 focus:outline-none focus:border-sage placeholder-ink-muted resize-none transition-colors duration-150"></textarea>
            </div>

            <button
              @click="submit"
              :disabled="loading"
              class="w-full h-11 inline-flex items-center justify-center gap-2 bg-ink hover:bg-white disabled:opacity-50 text-canvas text-sm font-medium rounded-lg transition-colors duration-150 active:scale-[0.99]">
              <Send :size="15" :stroke-width="1.5" />
              <span>{{ loading ? 'Submitting...' : 'Submit report' }}</span>
            </button>
          </div>
        </div>

        <!-- Map panel -->
        <div class="lg:col-span-7 bg-surface border border-hairline rounded-2xl overflow-hidden flex flex-col">
          <div class="px-5 py-4 border-b border-hairline flex items-center justify-between">
            <div class="flex items-center gap-2">
              <MapPin :size="16" :stroke-width="1.5" class="text-sage" />
              <h2 class="text-sm font-medium text-ink">Select location on map</h2>
            </div>
            <span class="text-xs text-ink-muted">Click anywhere to drop a pin</span>
          </div>
          <div id="map" class="h-80 lg:flex-1 lg:min-h-[420px]"></div>
        </div>
      </div>
    </main>
  </div>
</template>
