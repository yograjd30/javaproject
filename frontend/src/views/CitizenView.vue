<script setup>
import { ref, onMounted } from 'vue'
import { Crosshair, Send, CheckCircle2, AlertCircle, MapPin, Users, Camera, RotateCcw } from 'lucide-vue-next'
import { user } from '../composables/useUser.js'
import NavBar from '../components/NavBar.vue'
import { API_BASE } from '../config.js'

const name           = ref(user.email || '')
const location       = ref('')
const issue          = ref('')
const wasteType      = ref('MIXED')
const lat            = ref(null)
const lng            = ref(null)
const beforePhotoUrl = ref('')
const successMsg     = ref('')
const error          = ref('')
const loading        = ref(false)
const myComplaints   = ref([])
const loadingList    = ref(true)

function handleBeforePhoto(e) {
  const file = e.target.files?.[0]
  if (!file) { beforePhotoUrl.value = ''; return }
  if (!file.type.startsWith('image/')) {
    error.value = 'Please choose an image file'
    return
  }
  if (file.size > 3 * 1024 * 1024) {
    error.value = 'Before photo must be under 3 MB'
    return
  }
  const reader = new FileReader()
  reader.onload = () => { beforePhotoUrl.value = reader.result }
  reader.readAsDataURL(file)
}

async function confirmCleanup(c) {
  error.value = ''
  const res = await fetch(API_BASE + `/api/complaints/${c.id}/confirm`, {
    method: 'POST',
    credentials: 'include',
  })
  const data = await res.json()
  if (res.ok) {
    successMsg.value = 'Cleanup confirmed. Thank you for verifying.'
    await loadMyComplaints()
  } else {
    error.value = data.error || 'Could not confirm cleanup'
  }
}

async function reopenCleanup(c) {
  const reason = window.prompt('Why are you reopening this complaint?')
  if (!reason || !reason.trim()) return
  error.value = ''
  const res = await fetch(API_BASE + `/api/complaints/${c.id}/reopen`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ reason: reason.trim() }),
    credentials: 'include',
  })
  const data = await res.json()
  if (res.ok) {
    successMsg.value = 'Complaint reopened and sent back to the crew.'
    await loadMyComplaints()
  } else {
    error.value = data.error || 'Could not reopen complaint'
  }
}

const wasteTypes = [
  { value: 'MIXED',        label: 'Mixed waste' },
  { value: 'ORGANIC',      label: 'Organic / wet' },
  { value: 'PLASTIC',      label: 'Plastic / dry' },
  { value: 'E_WASTE',      label: 'E-waste' },
  { value: 'CONSTRUCTION', label: 'Construction debris' },
  { value: 'MEDICAL',      label: 'Medical / bio-hazard' },
]

function formatWasteType(type) {
  const match = wasteTypes.find(t => t.value === type)
  return match ? match.label : (type || 'Mixed waste')
}

async function loadMyComplaints() {
  loadingList.value = true
  const res = await fetch(API_BASE + '/api/my-complaints', { credentials: 'include' })
  if (res.ok) myComplaints.value = await res.json()
  loadingList.value = false
}

async function submit() {
  if (!name.value || !location.value || !issue.value) {
    error.value = 'Please fill in all fields'
    return
  }
  error.value      = ''
  successMsg.value = ''
  loading.value    = true

  const res = await fetch(API_BASE + '/api/complaints', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      userName:       name.value,
      location:       location.value,
      issue:          issue.value,
      wasteType:      wasteType.value,
      latitude:       lat.value !== null ? Number(lat.value) : null,
      longitude:      lng.value !== null ? Number(lng.value) : null,
      beforePhotoUrl: beforePhotoUrl.value || null,
    }),
    credentials: 'include',
  })

  loading.value = false
  if (res.ok) {
    const data = await res.json()
    successMsg.value = data.merged
      ? `Joined existing nearby task — ${data.reportCount} people reported this (priority: ${data.priority})`
      : 'Report submitted to the dispatch queue'
    name.value           = user.email || ''
    location.value       = ''
    issue.value          = ''
    wasteType.value      = 'MIXED'
    lat.value            = null
    lng.value            = null
    beforePhotoUrl.value = ''
    await loadMyComplaints()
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
      lat.value = Number(pos.coords.latitude.toFixed(6))
      lng.value = Number(pos.coords.longitude.toFixed(6))
      location.value = `GPS: ${lat.value}, ${lng.value}`
    },
    () => { error.value = 'Could not get your location. Please type it manually.' }
  )
}

function statusDotClass(status) {
  if (status === 'CLEANED') return 'bg-sage'
  if (status === 'ASSIGNED') return 'bg-slate-blue'
  return 'bg-amber'
}

function statusTextClass(status) {
  if (status === 'CLEANED') return 'text-sage'
  if (status === 'ASSIGNED') return 'text-slate-blue'
  return 'text-amber'
}

function priorityClass(priority) {
  if (priority === 'URGENT') return 'text-danger border-danger/30 bg-danger-muted'
  if (priority === 'HIGH') return 'text-amber border-amber/30 bg-amber-muted'
  return 'text-ink-muted border-hairline bg-surface-deep'
}

let map = null
onMounted(async () => {
  loadMyComplaints()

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
    lat.value = Number(e.latlng.lat.toFixed(6))
    lng.value = Number(e.latlng.lng.toFixed(6))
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
          Pin the location on the map or use GPS coordinates. Duplicate reports within 50 m with the same waste type merge automatically.
        </p>
      </div>

      <!-- Success banner -->
      <div
        v-if="successMsg"
        class="mb-6 p-4 rounded-xl bg-sage-muted border border-sage/30 text-sage text-sm flex items-center justify-between gap-4 animate-enter">
        <div class="flex items-center gap-2.5">
          <CheckCircle2 :size="18" :stroke-width="1.5" class="shrink-0" />
          <span>{{ successMsg }}</span>
        </div>
        <button @click="successMsg = ''" class="text-xs text-ink underline underline-offset-4 hover:text-sage shrink-0">
          Dismiss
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
              <label class="text-xs text-ink-secondary mb-1.5 block">Waste type</label>
              <select
                v-model="wasteType"
                class="w-full h-10 bg-surface-deep border border-hairline text-ink text-sm rounded-lg px-3 focus:outline-none focus:border-sage transition-colors duration-150">
                <option v-for="t in wasteTypes" :key="t.value" :value="t.value">{{ t.label }}</option>
              </select>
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

            <div>
              <label class="text-xs text-ink-secondary mb-1.5 block">Before photo (optional)</label>
              <label class="flex items-center gap-2 h-10 px-3 rounded-lg bg-surface-deep border border-hairline text-xs text-ink-secondary hover:border-sage/50 cursor-pointer transition-colors">
                <Camera :size="15" :stroke-width="1.5" />
                <span>{{ beforePhotoUrl ? 'Photo attached (click to change)' : 'Upload before photo' }}</span>
                <input type="file" accept="image/*" class="hidden" @change="handleBeforePhoto" />
              </label>
              <img v-if="beforePhotoUrl" :src="beforePhotoUrl" alt="Before preview" class="mt-2 h-24 w-auto rounded-lg border border-hairline object-cover" />
            </div>

            <button
              @click="submit"
              :disabled="loading"
              class="w-full h-11 inline-flex items-center justify-center gap-2 bg-[#164B35] hover:bg-[#113C2A] disabled:opacity-50 text-white text-sm font-medium rounded-lg transition-colors duration-150 active:scale-[0.99]">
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

      <!-- My complaints section -->
      <section class="mt-10 animate-enter-delay-2">
        <div class="flex items-center justify-between mb-4">
          <h2 class="text-lg font-medium text-ink">My complaints</h2>
          <span class="text-xs text-ink-muted font-mono-tabular">{{ myComplaints.length }} total</span>
        </div>

        <div v-if="loadingList" class="bg-surface border border-hairline rounded-xl py-12 text-center text-sm text-ink-muted">
          Loading your complaints...
        </div>

        <div
          v-else-if="myComplaints.length === 0"
          class="bg-surface border border-hairline rounded-xl py-12 text-center text-sm text-ink-muted">
          You have not submitted any complaints yet
        </div>

        <div v-else class="space-y-3">
          <article
            v-for="c in myComplaints"
            :key="c.id"
            class="bg-surface border border-hairline rounded-xl p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
            <div class="flex-1 min-w-0">
              <div class="flex flex-wrap items-center gap-2.5 mb-1.5">
                <span class="inline-flex items-center gap-1.5 text-xs font-medium" :class="statusTextClass(c.status)">
                  <span class="w-1.5 h-1.5 rounded-full" :class="statusDotClass(c.status)"></span>
                  <span>{{ c.status === 'CLEANED' ? 'Cleaned' : c.status === 'ASSIGNED' ? 'Assigned' : 'New' }}</span>
                </span>
                <span class="text-xs px-2 py-0.5 rounded border border-hairline bg-surface-deep text-ink-secondary">
                  {{ formatWasteType(c.wasteType) }}
                </span>
                <span
                  v-if="c.priority && c.priority !== 'NORMAL'"
                  :class="priorityClass(c.priority)"
                  class="text-xs px-2 py-0.5 rounded border font-medium">
                  {{ c.priority === 'URGENT' ? 'Urgent' : 'High priority' }}
                </span>
                <span
                  v-if="c.reportCount > 1"
                  class="inline-flex items-center gap-1 text-xs text-ink-secondary font-mono-tabular">
                  <Users :size="13" :stroke-width="1.5" />
                  <span>{{ c.reportCount }} people reported this</span>
                </span>
              </div>
              <p class="text-sm text-ink font-medium">{{ c.issue }}</p>
              <p class="text-xs text-ink-muted font-mono-tabular mt-1 truncate">{{ c.location }}</p>
              <p v-if="c.citizenConfirmation === 'REOPENED' && c.reopenReason" class="text-xs text-amber mt-1.5">
                Reopened: {{ c.reopenReason }}
              </p>

              <!-- Side-by-side Before / After photos -->
              <div v-if="c.beforePhotoUrl || c.afterPhotoUrl" class="grid grid-cols-2 gap-3 mt-3 max-w-md">
                <div class="bg-surface-deep border border-hairline rounded-lg p-2">
                  <div class="text-[11px] text-ink-muted mb-1">Before</div>
                  <img v-if="c.beforePhotoUrl" :src="c.beforePhotoUrl" alt="Before cleanup" class="w-full h-28 object-cover rounded" />
                  <div v-else class="h-28 flex items-center justify-center text-[11px] text-ink-muted">No photo</div>
                </div>
                <div class="bg-surface-deep border border-hairline rounded-lg p-2">
                  <div class="text-[11px] text-ink-muted mb-1">After</div>
                  <img v-if="c.afterPhotoUrl" :src="c.afterPhotoUrl" alt="After cleanup" class="w-full h-28 object-cover rounded" />
                  <div v-else class="h-28 flex items-center justify-center text-[11px] text-ink-muted">Pending</div>
                </div>
              </div>
            </div>

            <div class="flex flex-col sm:items-end gap-2 shrink-0">
              <span
                v-if="c.citizenConfirmation === 'CONFIRMED'"
                class="text-xs text-sage font-medium inline-flex items-center gap-1">
                <CheckCircle2 :size="14" :stroke-width="1.5" />
                <span>Confirmed by you</span>
              </span>
              <div v-else-if="c.status === 'CLEANED'" class="flex items-center gap-2">
                <button
                  @click="confirmCleanup(c)"
                  class="h-8 px-3 rounded-lg bg-sage-muted border border-sage/30 hover:border-sage/60 text-sage text-xs font-medium inline-flex items-center gap-1.5">
                  <CheckCircle2 :size="13" :stroke-width="1.5" />
                  <span>Confirm</span>
                </button>
                <button
                  @click="reopenCleanup(c)"
                  class="h-8 px-3 rounded-lg bg-amber-muted border border-amber/30 hover:border-amber/60 text-amber text-xs font-medium inline-flex items-center gap-1.5">
                  <RotateCcw :size="13" :stroke-width="1.5" />
                  <span>Reopen</span>
                </button>
              </div>
            </div>
          </article>
        </div>
      </section>
    </main>
  </div>
</template>
