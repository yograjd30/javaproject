<script setup>
import { ref, onMounted, onUnmounted } from 'vue'
import { Check, CheckCircle2, MapPin, Navigation, Square, Camera, AlertCircle } from 'lucide-vue-next'
import { user } from '../composables/useUser.js'
import NavBar from '../components/NavBar.vue'
import { API_BASE } from '../config.js'

const complaints   = ref([])
const loading      = ref(true)
const gpsActive    = ref(false)
const gpsStatus    = ref('Telemetry inactive')
const errorMsg     = ref('')
const successMsg   = ref('')
const afterPhotos  = ref({})
const submittingId = ref(null)
let gpsInterval    = null

onMounted(async () => {
  const res = await fetch(API_BASE + '/api/worker/complaints', { credentials: 'include' })
  if (res.ok) complaints.value = await res.json()
  loading.value = false
})

function handleAfterPhoto(complaintId, e) {
  const file = e.target.files?.[0]
  if (!file) return
  if (!file.type.startsWith('image/')) {
    errorMsg.value = 'Please select a valid image file'
    return
  }
  if (file.size > 3 * 1024 * 1024) {
    errorMsg.value = 'After photo must be under 3 MB'
    return
  }
  const reader = new FileReader()
  reader.onload = () => {
    afterPhotos.value = { ...afterPhotos.value, [complaintId]: reader.result }
    errorMsg.value = ''
  }
  reader.readAsDataURL(file)
}

function getCurrentPosition() {
  return new Promise((resolve, reject) => {
    if (!navigator.geolocation) {
      reject(new Error('GPS is not supported in this browser'))
      return
    }
    navigator.geolocation.getCurrentPosition(
      pos => resolve({ lat: pos.coords.latitude, lng: pos.coords.longitude }),
      () => reject(new Error('Could not get your GPS location. Allow location access to verify within 100 m.')),
      { enableHighAccuracy: true, timeout: 10000 }
    )
  })
}

function startGPS() {
  if (!navigator.geolocation) {
    gpsStatus.value = 'GPS unsupported in this browser'
    return
  }
  gpsActive.value = true
  gpsStatus.value = 'Broadcasting position every 30s'
  sendLocation()
  gpsInterval = setInterval(sendLocation, 30000)
}

function stopGPS() {
  gpsActive.value = false
  gpsStatus.value = 'Telemetry paused'
  clearInterval(gpsInterval)
}

function sendLocation() {
  navigator.geolocation.getCurrentPosition(async (pos) => {
    await fetch(API_BASE + '/api/worker/location', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ lat: pos.coords.latitude, lng: pos.coords.longitude }),
      credentials: 'include',
    })
  })
}

// Mark cleaned: requires after photo + server-side 100 m GPS proximity check
async function markCleaned(c) {
  errorMsg.value = ''
  successMsg.value = ''
  const photo = afterPhotos.value[c.id]
  if (!photo) {
    errorMsg.value = 'Upload an after photo before marking this task cleaned'
    return
  }

  submittingId.value = c.id
  let coords = { lat: null, lng: null }
  if (c.latitude != null && c.longitude != null) {
    try {
      coords = await getCurrentPosition()
    } catch (err) {
      errorMsg.value = err.message
      submittingId.value = null
      return
    }
  }

  const res = await fetch(API_BASE + '/api/worker/clean', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      complaintId: c.id,
      afterPhotoUrl: photo,
      lat: coords.lat,
      lng: coords.lng,
    }),
    credentials: 'include',
  })
  submittingId.value = null
  const data = await res.json()
  if (res.ok) {
    successMsg.value = 'Task marked cleaned and verified. Waiting for citizen confirmation.'
    const listRes = await fetch(API_BASE + '/api/worker/complaints', { credentials: 'include' })
    if (listRes.ok) complaints.value = await listRes.json()
  } else {
    errorMsg.value = data.error || 'Could not complete verification'
  }
}

function statusLabel(status) {
  if (status === 'CLEANED') return 'Cleaned'
  if (status === 'ASSIGNED') return 'Assigned'
  return 'New'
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

onUnmounted(() => clearInterval(gpsInterval))
</script>

<template>
  <div class="min-h-screen bg-canvas">
    <NavBar />

    <main class="max-w-5xl mx-auto px-6 py-8">
      <!-- Header -->
      <div class="flex flex-col sm:flex-row sm:items-end justify-between gap-6 mb-8 animate-enter">
        <div>
          <h1 class="text-2xl sm:text-3xl font-medium tracking-tight text-ink">Assigned tasks</h1>
          <p class="text-sm text-ink-secondary mt-1 font-mono-tabular">{{ user.email }}</p>
        </div>

        <!-- GPS telemetry panel -->
        <div class="bg-surface border border-hairline rounded-xl p-4 flex items-center gap-5">
          <div>
            <div class="flex items-center gap-2 text-xs text-ink-secondary">
              <span
                class="w-1.5 h-1.5 rounded-full"
                :class="gpsActive ? 'bg-sage' : 'bg-ink-muted'"></span>
              <span>{{ gpsStatus }}</span>
            </div>
          </div>

          <button
            v-if="!gpsActive"
            @click="startGPS"
            class="h-9 px-3.5 inline-flex items-center gap-2 bg-[#164B35] hover:bg-[#113C2A] text-white text-xs font-medium rounded-lg transition-colors duration-150 active:scale-[0.98] whitespace-nowrap">
            <Navigation :size="14" :stroke-width="1.5" />
            <span>Start GPS</span>
          </button>
          <button
            v-else
            @click="stopGPS"
            class="h-9 px-3.5 inline-flex items-center gap-2 bg-danger-muted border border-danger/30 hover:border-danger/60 text-danger text-xs font-medium rounded-lg transition-colors duration-150 active:scale-[0.98] whitespace-nowrap">
            <Square :size="12" :stroke-width="1.5" />
            <span>Stop GPS</span>
          </button>
        </div>
      </div>

      <div v-if="errorMsg" class="mb-5 p-3 rounded-lg bg-danger-muted border border-danger/30 text-danger text-sm flex items-center gap-2">
        <AlertCircle :size="16" :stroke-width="1.5" class="shrink-0" />
        <span>{{ errorMsg }}</span>
      </div>
      <div v-if="successMsg" class="mb-5 p-3 rounded-lg bg-sage-muted border border-sage/30 text-sage text-sm flex items-center gap-2">
        <CheckCircle2 :size="16" :stroke-width="1.5" class="shrink-0" />
        <span>{{ successMsg }}</span>
      </div>

      <div v-if="loading" class="bg-surface border border-hairline rounded-xl py-20 text-center text-sm text-ink-muted">
        Loading assigned tasks...
      </div>

      <div
        v-else-if="complaints.length === 0"
        class="bg-surface border border-hairline rounded-xl py-20 text-center text-sm text-ink-muted">
        No tasks currently assigned to you
      </div>

      <div v-else class="space-y-3 animate-enter-delay-1">
        <article
          v-for="c in complaints"
          :key="c.id"
          class="bg-surface border border-hairline hover:border-hairline-strong rounded-xl p-5 transition-colors duration-150">
          <div class="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
            <div class="flex-1 min-w-0">
              <div class="flex flex-wrap items-center gap-2.5 mb-2">
                <span class="inline-flex items-center gap-1.5 text-xs font-medium" :class="statusTextClass(c.status)">
                  <span class="w-1.5 h-1.5 rounded-full" :class="statusDotClass(c.status)"></span>
                  <span>{{ statusLabel(c.status) }}</span>
                </span>
                <span class="text-[11px] px-1.5 py-0.5 rounded border border-hairline bg-surface-deep text-ink-muted">
                  {{ c.wasteType || 'MIXED' }}
                </span>
                <span
                  v-if="c.priority === 'URGENT'"
                  class="text-[11px] px-1.5 py-0.5 rounded border border-danger/30 bg-danger-muted text-danger font-medium">
                  Urgent
                </span>
                <span
                  v-else-if="c.priority === 'HIGH'"
                  class="text-[11px] px-1.5 py-0.5 rounded border border-amber/30 bg-amber-muted text-amber font-medium">
                  High
                </span>
                <span v-if="c.reportCount > 1" class="text-xs text-ink-secondary font-mono-tabular">
                  {{ c.reportCount }} people reported this
                </span>
                <span class="text-xs text-ink-muted">Reported by {{ c.userName }}</span>
              </div>
              <p class="text-sm text-ink font-medium">{{ c.issue }}</p>
              <div class="flex items-center gap-1.5 text-xs text-ink-muted font-mono-tabular mt-2">
                <MapPin :size="13" :stroke-width="1.5" class="shrink-0" />
                <span class="truncate">{{ c.location }}</span>
              </div>
              <p v-if="c.citizenConfirmation === 'REOPENED' && c.reopenReason" class="text-xs text-amber mt-2">
                Reopened by citizen: {{ c.reopenReason }}
              </p>

              <!-- Side-by-side Before / After photos -->
              <div v-if="c.beforePhotoUrl || c.afterPhotoUrl || afterPhotos[c.id]" class="grid grid-cols-2 gap-3 mt-3 max-w-md">
                <div class="bg-surface-deep border border-hairline rounded-lg p-2">
                  <div class="text-[11px] text-ink-muted mb-1">Before</div>
                  <img v-if="c.beforePhotoUrl" :src="c.beforePhotoUrl" alt="Before cleanup" class="w-full h-24 object-cover rounded" />
                  <div v-else class="h-24 flex items-center justify-center text-[11px] text-ink-muted">No photo</div>
                </div>
                <div class="bg-surface-deep border border-hairline rounded-lg p-2">
                  <div class="text-[11px] text-ink-muted mb-1">After</div>
                  <img v-if="afterPhotos[c.id] || c.afterPhotoUrl" :src="afterPhotos[c.id] || c.afterPhotoUrl" alt="After cleanup" class="w-full h-24 object-cover rounded" />
                  <div v-else class="h-24 flex items-center justify-center text-[11px] text-ink-muted">Upload required</div>
                </div>
              </div>
            </div>

            <div class="shrink-0 flex flex-col gap-2 items-stretch sm:items-end">
              <template v-if="c.status !== 'CLEANED'">
                <label class="h-9 px-3 inline-flex items-center justify-center gap-1.5 bg-surface-deep border border-hairline hover:border-sage/50 text-ink-secondary text-xs rounded-lg cursor-pointer transition-colors whitespace-nowrap">
                  <Camera :size="14" :stroke-width="1.5" />
                  <span>{{ afterPhotos[c.id] ? 'Change photo' : 'After photo' }}</span>
                  <input type="file" accept="image/*" capture="environment" class="hidden" @change="handleAfterPhoto(c.id, $event)" />
                </label>
                <button
                  @click="markCleaned(c)"
                  :disabled="submittingId === c.id"
                  class="h-9 px-3.5 inline-flex items-center justify-center gap-1.5 bg-sage-muted border border-sage/30 hover:border-sage/60 disabled:opacity-50 text-sage text-xs font-medium rounded-lg transition-colors duration-150 active:scale-[0.98] whitespace-nowrap">
                  <Check :size="14" :stroke-width="1.5" />
                  <span>{{ submittingId === c.id ? 'Verifying...' : 'Mark cleaned' }}</span>
                </button>
              </template>
              <span
                v-else
                class="inline-flex items-center gap-1.5 text-xs text-sage font-medium">
                <CheckCircle2 :size="15" :stroke-width="1.5" />
                <span>{{ c.citizenConfirmation === 'CONFIRMED' ? 'Confirmed' : 'Completed' }}</span>
              </span>
            </div>
          </div>
        </article>
      </div>
    </main>
  </div>
</template>
