<script setup>
import { ref, onMounted, onUnmounted } from 'vue'
import { Check, CheckCircle2, MapPin, Navigation, Square } from 'lucide-vue-next'
import { user } from '../composables/useUser.js'
import NavBar from '../components/NavBar.vue'
import { API_BASE } from '../config.js'

const complaints = ref([])
const loading    = ref(true)
const gpsActive  = ref(false)
const gpsStatus  = ref('Telemetry inactive')
let gpsInterval  = null

onMounted(async () => {
  const res = await fetch(API_BASE + '/api/worker/complaints', { credentials: 'include' })
  if (res.ok) complaints.value = await res.json()
  loading.value = false
})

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

// Mark a complaint as cleaned (photoVerified=true triggers Green Points awards on server)
async function markCleaned(id) {
  await fetch(API_BASE + '/api/worker/clean', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ complaintId: id, photoVerified: true }),
    credentials: 'include',
  })
  const res = await fetch(API_BASE + '/api/worker/complaints', { credentials: 'include' })
  if (res.ok) complaints.value = await res.json()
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
            class="h-9 px-3.5 inline-flex items-center gap-2 bg-ink hover:bg-white text-canvas text-xs font-medium rounded-lg transition-colors duration-150 active:scale-[0.98] whitespace-nowrap">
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
            </div>

            <div class="shrink-0">
              <button
                v-if="c.status !== 'CLEANED'"
                @click="markCleaned(c.id)"
                class="h-9 px-3.5 inline-flex items-center gap-1.5 bg-sage-muted border border-sage/30 hover:border-sage/60 text-sage text-xs font-medium rounded-lg transition-colors duration-150 active:scale-[0.98] whitespace-nowrap">
                <Check :size="14" :stroke-width="1.5" />
                <span>Mark cleaned</span>
              </button>
              <span
                v-else
                class="inline-flex items-center gap-1.5 text-xs text-sage font-medium">
                <CheckCircle2 :size="15" :stroke-width="1.5" />
                <span>Completed</span>
              </span>
            </div>
          </div>
        </article>
      </div>
    </main>
  </div>
</template>
