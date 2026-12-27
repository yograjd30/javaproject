<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { MapPin, RefreshCw, Ban, Gift, UserPlus } from 'lucide-vue-next'
import NavBar from '../components/NavBar.vue'
import { API_BASE } from '../config.js'

const router     = useRouter()
const complaints = ref([])
const workers    = ref([])
const coupons    = ref([])
const loading    = ref(true)
const filter     = ref('ALL')
const toast      = ref('')

const newCouponName = ref('')
const newCouponDesc = ref('')
const newCouponCost = ref(30)

const canteenUsername = ref('')
const canteenPassword = ref('')
const canteenDisplay  = ref('')

async function loadData() {
  const [cRes, wRes, cpRes] = await Promise.all([
    fetch(API_BASE + '/api/admin/complaints', { credentials: 'include' }),
    fetch(API_BASE + '/api/admin/workers',    { credentials: 'include' }),
    fetch(API_BASE + '/api/admin/coupons',    { credentials: 'include' }),
  ])
  if (cRes.ok)  complaints.value = await cRes.json()
  if (wRes.ok)  workers.value    = await wRes.json()
  if (cpRes.ok) coupons.value    = await cpRes.json()
  loading.value = false
}

async function rejectComplaint(c) {
  const reason = window.prompt('Reason for rejecting this report (points will be reversed):', 'Fake or duplicate report')
  if (reason === null) return
  const res = await fetch(API_BASE + '/api/admin/reject', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ complaintId: c.id, reason }),
    credentials: 'include',
  })
  if (res.ok) {
    const data = await res.json()
    toast.value = `Report rejected (${data.reversedPoints} pts reversed)`
    await loadData()
  }
}

async function addCoupon() {
  if (!newCouponName.value.trim() || newCouponCost.value <= 0) return
  const res = await fetch(API_BASE + '/api/admin/coupons', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      name: newCouponName.value.trim(),
      description: newCouponDesc.value.trim(),
      cost: Number(newCouponCost.value),
      active: true,
    }),
    credentials: 'include',
  })
  if (res.ok) {
    newCouponName.value = ''
    newCouponDesc.value = ''
    newCouponCost.value = 30
    toast.value = 'Coupon added'
    await loadData()
  }
}

async function updateCouponCost(coupon, cost) {
  const num = Number(cost)
  if (!num || num <= 0) return
  const res = await fetch(API_BASE + `/api/admin/coupons/${coupon.id}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ cost: num }),
    credentials: 'include',
  })
  if (res.ok) {
    toast.value = `Updated ${coupon.name} to ${num} pts`
    await loadData()
  }
}

async function createCanteen() {
  if (!canteenUsername.value.trim() || !canteenPassword.value.trim()) return
  const res = await fetch(API_BASE + '/api/admin/users/canteen', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      username: canteenUsername.value.trim(),
      password: canteenPassword.value,
      displayName: canteenDisplay.value.trim(),
    }),
    credentials: 'include',
  })
  const data = await res.json()
  if (res.ok) {
    toast.value = `Created CANTEEN account: ${data.username}`
    canteenUsername.value = ''
    canteenPassword.value = ''
    canteenDisplay.value = ''
  } else {
    toast.value = data.error || 'Could not create account'
  }
}

onMounted(loadData)

async function assign(complaintId, workerName) {
  if (!workerName) return
  await fetch(API_BASE + '/api/admin/assign', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ complaintId, workerName }),
    credentials: 'include',
  })
  const res = await fetch(API_BASE + '/api/admin/complaints', { credentials: 'include' })
  if (res.ok) complaints.value = await res.json()
}

const totalCount    = computed(() => complaints.value.length)
const newCount      = computed(() => complaints.value.filter(c => c.status === 'NEW').length)
const assignedCount = computed(() => complaints.value.filter(c => c.status === 'ASSIGNED').length)
const cleanedCount  = computed(() => complaints.value.filter(c => c.status === 'CLEANED').length)

const filteredComplaints = computed(() => {
  if (filter.value === 'ALL') return complaints.value
  return complaints.value.filter(c => c.status === filter.value)
})

function statusLabel(status) {
  if (status === 'CLEANED') return 'Cleaned'
  if (status === 'ASSIGNED') return 'Assigned'
  if (status === 'REJECTED') return 'Rejected'
  return 'New'
}

function statusDotClass(status) {
  if (status === 'CLEANED') return 'bg-sage'
  if (status === 'ASSIGNED') return 'bg-slate-blue'
  if (status === 'REJECTED') return 'bg-danger'
  return 'bg-amber'
}

function statusTextClass(status) {
  if (status === 'CLEANED') return 'text-sage'
  if (status === 'ASSIGNED') return 'text-slate-blue'
  if (status === 'REJECTED') return 'text-danger'
  return 'text-amber'
}
</script>

<template>
  <div class="min-h-screen bg-canvas">
    <NavBar />

    <main class="max-w-7xl mx-auto px-6 py-8">
      <!-- Page header -->
      <div class="flex flex-col sm:flex-row sm:items-end justify-between gap-4 mb-8 animate-enter">
        <div>
          <h1 class="text-2xl sm:text-3xl font-medium tracking-tight text-ink">Dispatch operations</h1>
          <p class="text-sm text-ink-secondary mt-1">
            Monitor citizen reports, assign field crews, and inspect live GPS routes
          </p>
        </div>

        <button
          @click="loadData"
          class="inline-flex items-center gap-2 h-9 px-3.5 rounded-lg border border-hairline bg-surface text-sm text-ink-secondary hover:text-ink hover:border-hairline-strong transition-colors duration-150 self-start sm:self-auto active:scale-[0.99]">
          <RefreshCw :size="15" :stroke-width="1.5" />
          <span>Refresh</span>
        </button>
      </div>

      <!-- Summary metrics -->
      <div class="grid grid-cols-2 lg:grid-cols-4 gap-4 mb-8 animate-enter-delay-1">
        <div class="bg-surface border border-hairline rounded-xl p-5">
          <div class="text-xs text-ink-muted">Total reports</div>
          <div class="text-3xl font-medium text-ink font-mono-tabular mt-2">{{ totalCount }}</div>
        </div>
        <div class="bg-surface border border-hairline rounded-xl p-5">
          <div class="flex items-center gap-2 text-xs text-ink-muted">
            <span class="w-1.5 h-1.5 rounded-full bg-amber"></span>
            <span>Awaiting dispatch</span>
          </div>
          <div class="text-3xl font-medium text-ink font-mono-tabular mt-2">{{ newCount }}</div>
        </div>
        <div class="bg-surface border border-hairline rounded-xl p-5">
          <div class="flex items-center gap-2 text-xs text-ink-muted">
            <span class="w-1.5 h-1.5 rounded-full bg-slate-blue"></span>
            <span>Crew assigned</span>
          </div>
          <div class="text-3xl font-medium text-ink font-mono-tabular mt-2">{{ assignedCount }}</div>
        </div>
        <div class="bg-surface border border-hairline rounded-xl p-5">
          <div class="flex items-center gap-2 text-xs text-ink-muted">
            <span class="w-1.5 h-1.5 rounded-full bg-sage"></span>
            <span>Resolved</span>
          </div>
          <div class="text-3xl font-medium text-sage font-mono-tabular mt-2">{{ cleanedCount }}</div>
        </div>
      </div>

      <!-- Filter bar -->
      <div class="flex items-center justify-between gap-4 mb-4 animate-enter-delay-2">
        <div class="inline-flex items-center p-1 rounded-lg bg-surface border border-hairline gap-1">
          <button
            v-for="tab in [
              { id: 'ALL', label: 'All' },
              { id: 'NEW', label: 'New' },
              { id: 'ASSIGNED', label: 'Assigned' },
              { id: 'CLEANED', label: 'Cleaned' }
            ]"
            :key="tab.id"
            @click="filter = tab.id"
            :class="filter === tab.id
              ? 'bg-surface-raised text-ink border-hairline-strong'
              : 'text-ink-muted border-transparent hover:text-ink-secondary'"
            class="h-7 px-3 rounded-md border text-xs font-medium transition-colors duration-150">
            {{ tab.label }}
          </button>
        </div>
        <span class="text-xs text-ink-muted font-mono-tabular">
          Showing {{ filteredComplaints.length }} of {{ totalCount }}
        </span>
      </div>

      <!-- Loading state -->
      <div v-if="loading" class="bg-surface border border-hairline rounded-xl py-20 text-center text-sm text-ink-muted">
        Loading dispatch queue...
      </div>

      <!-- Complaints table -->
      <div v-else class="bg-surface border border-hairline rounded-xl overflow-hidden animate-enter-delay-2">
        <div class="overflow-x-auto">
          <table class="w-full text-left border-collapse">
            <thead>
              <tr class="border-b border-hairline text-xs text-ink-muted bg-surface-deep/40">
                <th class="px-5 py-3.5 font-medium">Citizen</th>
                <th class="px-5 py-3.5 font-medium">Reported issue</th>
                <th class="px-5 py-3.5 font-medium">Location</th>
                <th class="px-5 py-3.5 font-medium">Status</th>
                <th class="px-5 py-3.5 font-medium">Assigned crew</th>
                <th class="px-5 py-3.5 font-medium text-right">Route</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="c in filteredComplaints"
                :key="c.id"
                class="border-b border-hairline last:border-b-0 hover:bg-surface-raised/50 transition-colors duration-150">
                <td class="px-5 py-4 text-sm text-ink font-medium whitespace-nowrap">{{ c.userName }}</td>
                <td class="px-5 py-4 text-sm text-ink-secondary max-w-xs">
                  <div class="truncate" :title="c.issue">{{ c.issue }}</div>
                  <div class="flex flex-wrap items-center gap-2 mt-1">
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
                    <span v-if="c.reportCount > 1" class="text-[11px] text-ink-muted font-mono-tabular">
                      {{ c.reportCount }} people reported this
                    </span>
                  </div>
                </td>
                <td class="px-5 py-4 text-xs text-ink-muted font-mono-tabular max-w-[220px] truncate" :title="c.location">
                  {{ c.location }}
                </td>
                <td class="px-5 py-4 whitespace-nowrap">
                  <span class="inline-flex items-center gap-2 text-xs font-medium" :class="statusTextClass(c.status)">
                    <span class="w-1.5 h-1.5 rounded-full" :class="statusDotClass(c.status)"></span>
                    <span>{{ statusLabel(c.status) }}</span>
                  </span>
                </td>
                <td class="px-5 py-4 whitespace-nowrap">
                  <select
                    @change="assign(c.id, $event.target.value)"
                    class="h-8 bg-surface-deep border border-hairline text-ink rounded-lg px-2.5 text-xs focus:outline-none focus:border-sage transition-colors duration-150">
                    <option value="">Unassigned</option>
                    <option
                      v-for="w in workers"
                      :key="w.id"
                      :value="w.username"
                      :selected="w.username === c.assignedWorker">
                      {{ w.username }}
                    </option>
                  </select>
                </td>
                <td class="px-5 py-4 text-right whitespace-nowrap">
                  <div class="inline-flex items-center gap-2">
                    <button
                      v-if="c.assignedWorker"
                      @click="router.push(`/admin/worker/${c.assignedWorker}`)"
                      class="inline-flex items-center gap-1.5 h-8 px-2.5 rounded-lg border border-hairline bg-surface-raised/50 text-xs text-ink-secondary hover:text-sage hover:border-sage/40 transition-colors duration-150">
                      <MapPin :size="14" :stroke-width="1.5" />
                      <span>Track route</span>
                    </button>
                    <button
                      v-if="c.status !== 'REJECTED'"
                      @click="rejectComplaint(c)"
                      title="Reject report and reverse points"
                      class="inline-flex items-center gap-1 h-8 px-2 rounded-lg border border-hairline bg-surface-raised/50 text-xs text-ink-muted hover:text-danger hover:border-danger/40 transition-colors duration-150">
                      <Ban :size="13" :stroke-width="1.5" />
                      <span>Reject</span>
                    </button>
                  </div>
                </td>
              </tr>
              <tr v-if="filteredComplaints.length === 0">
                <td colspan="6" class="px-5 py-14 text-center text-sm text-ink-muted">
                  No complaints match this filter
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <!-- Admin Green Points & Canteen management -->
      <div v-if="toast" class="mt-6 p-3 rounded-lg bg-sage-muted border border-sage/30 text-sage text-sm flex items-center justify-between">
        <span>{{ toast }}</span>
        <button @click="toast = ''" class="text-xs text-ink underline underline-offset-4">Dismiss</button>
      </div>

      <div class="grid grid-cols-1 lg:grid-cols-12 gap-6 mt-8">
        <section class="lg:col-span-7 bg-surface border border-hairline rounded-xl p-6">
          <div class="flex items-center gap-2 mb-4">
            <Gift :size="16" :stroke-width="1.5" class="text-sage" />
            <h2 class="text-sm font-medium text-ink">Manage coupons &amp; costs</h2>
          </div>

          <div class="space-y-2 mb-5">
            <div v-for="cp in coupons" :key="cp.id" class="flex items-center justify-between gap-3 p-3 rounded-lg bg-surface-deep border border-hairline">
              <div class="min-w-0">
                <div class="text-sm text-ink">{{ cp.name }}</div>
                <div class="text-xs text-ink-muted truncate">{{ cp.description }}</div>
              </div>
              <div class="flex items-center gap-2 shrink-0">
                <input
                  type="number"
                  min="1"
                  :value="cp.cost"
                  @change="updateCouponCost(cp, $event.target.value)"
                  class="w-20 h-8 bg-surface border border-hairline text-ink text-xs font-mono-tabular rounded-md px-2 focus:outline-none focus:border-sage" />
                <span class="text-xs text-ink-muted">pts</span>
              </div>
            </div>
          </div>

          <div class="grid grid-cols-1 sm:grid-cols-12 gap-2">
            <input v-model="newCouponName" placeholder="Coupon name" class="sm:col-span-4 h-9 bg-surface-deep border border-hairline text-ink text-xs rounded-lg px-3 focus:outline-none focus:border-sage" />
            <input v-model="newCouponDesc" placeholder="Short description" class="sm:col-span-4 h-9 bg-surface-deep border border-hairline text-ink text-xs rounded-lg px-3 focus:outline-none focus:border-sage" />
            <input v-model="newCouponCost" type="number" min="1" class="sm:col-span-2 h-9 bg-surface-deep border border-hairline text-ink text-xs font-mono-tabular rounded-lg px-2 focus:outline-none focus:border-sage" />
            <button @click="addCoupon" class="sm:col-span-2 h-9 bg-ink hover:bg-white text-canvas text-xs font-medium rounded-lg">Add</button>
          </div>
        </section>

        <section class="lg:col-span-5 bg-surface border border-hairline rounded-xl p-6">
          <div class="flex items-center gap-2 mb-4">
            <UserPlus :size="16" :stroke-width="1.5" class="text-sage" />
            <h2 class="text-sm font-medium text-ink">Create canteen account</h2>
          </div>
          <p class="text-xs text-ink-muted mb-4">Only admins can create CANTEEN staff logins for verifying student coupon codes.</p>
          <div class="space-y-3">
            <input v-model="canteenUsername" placeholder="Username (e.g. canteen2)" class="w-full h-9 bg-surface-deep border border-hairline text-ink text-xs rounded-lg px-3 focus:outline-none focus:border-sage" />
            <input v-model="canteenDisplay" placeholder="Display name (e.g. Block B Counter)" class="w-full h-9 bg-surface-deep border border-hairline text-ink text-xs rounded-lg px-3 focus:outline-none focus:border-sage" />
            <input v-model="canteenPassword" type="password" placeholder="Password" class="w-full h-9 bg-surface-deep border border-hairline text-ink text-xs rounded-lg px-3 focus:outline-none focus:border-sage" />
            <button @click="createCanteen" class="w-full h-9 bg-ink hover:bg-white text-canvas text-xs font-medium rounded-lg">Create CANTEEN account</button>
          </div>
        </section>
      </div>
    </main>
  </div>
</template>
