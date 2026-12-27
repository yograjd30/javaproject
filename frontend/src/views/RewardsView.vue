<script setup>
import { ref, onMounted } from 'vue'
import QRCode from 'qrcode'
import { Award, Gift, History, QrCode, Trophy, X, CheckCircle2, AlertCircle } from 'lucide-vue-next'
import NavBar from '../components/NavBar.vue'
import { API_BASE } from '../config.js'

const loading     = ref(true)
const error       = ref('')
const successMsg  = ref('')
const redeemingId = ref(null)
const summary     = ref({
  balance: 0,
  awardedToday: 0,
  dailyCap: 3,
  verifiedReports: 0,
  netEarned: 0,
  badges: [],
  coupons: [],
  redemptions: [],
  history: [],
  leaderboard: { yearMonth: '', departments: [] },
})

const activeQr = ref(null)
const qrDataUrl = ref('')

async function loadRewards() {
  loading.value = true
  error.value = ''
  const res = await fetch(API_BASE + '/api/rewards', { credentials: 'include' })
  if (res.ok) {
    summary.value = await res.json()
  } else {
    error.value = 'Could not load rewards data'
  }
  loading.value = false
}

async function redeem(coupon) {
  error.value = ''
  successMsg.value = ''
  redeemingId.value = coupon.id
  const res = await fetch(API_BASE + '/api/rewards/redeem', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ couponId: coupon.id }),
    credentials: 'include',
  })
  redeemingId.value = null
  const data = await res.json()
  if (res.ok) {
    successMsg.value = `Redeemed ${coupon.name} — code ${data.redemption.code} expires in 24 hours`
    await loadRewards()
    await openQr(data.redemption)
  } else {
    error.value = data.error || 'Could not redeem coupon'
  }
}

async function openQr(redemption) {
  activeQr.value = redemption
  qrDataUrl.value = await QRCode.toDataURL(redemption.code, {
    width: 220,
    margin: 2,
    color: { dark: '#111413', light: '#ffffff' },
  })
}

function closeQr() {
  activeQr.value = null
  qrDataUrl.value = ''
}

function formatDate(val) {
  if (!val) return '—'
  return new Date(val).toLocaleString()
}

function redemptionBadge(status) {
  if (status === 'USED') return 'text-ink-muted border-hairline bg-surface-deep'
  if (status === 'EXPIRED_REFUNDED') return 'text-amber border-amber/30 bg-amber-muted'
  return 'text-sage border-sage/30 bg-sage-muted'
}

function redemptionLabel(status) {
  if (status === 'USED') return 'Used'
  if (status === 'EXPIRED_REFUNDED') return 'Expired (refunded)'
  return 'Active'
}

onMounted(loadRewards)
</script>

<template>
  <div class="min-h-screen bg-canvas">
    <NavBar />

    <main class="max-w-7xl mx-auto px-6 py-8">
      <div class="flex flex-col sm:flex-row sm:items-end justify-between gap-4 mb-8 animate-enter">
        <div>
          <h1 class="text-2xl sm:text-3xl font-medium tracking-tight text-ink">Green Points</h1>
          <p class="text-sm text-ink-secondary mt-1">
            Earn 10 pts per verified report (3 pts for merged duplicates), up to {{ summary.dailyCap }} rewarded reports per day
          </p>
        </div>
        <div class="text-xs text-ink-muted font-mono-tabular">
          Today: {{ summary.awardedToday }} / {{ summary.dailyCap }} rewarded
        </div>
      </div>

      <div v-if="error" class="mb-6 p-3.5 rounded-lg bg-danger-muted border border-danger/30 text-danger text-sm flex items-center gap-2">
        <AlertCircle :size="16" :stroke-width="1.5" />
        <span>{{ error }}</span>
      </div>
      <div v-if="successMsg" class="mb-6 p-3.5 rounded-lg bg-sage-muted border border-sage/30 text-sage text-sm flex items-center justify-between gap-3">
        <div class="flex items-center gap-2">
          <CheckCircle2 :size="16" :stroke-width="1.5" />
          <span>{{ successMsg }}</span>
        </div>
        <button @click="successMsg = ''" class="text-xs text-ink underline underline-offset-4">Dismiss</button>
      </div>

      <div v-if="loading" class="bg-surface border border-hairline rounded-xl py-20 text-center text-sm text-ink-muted">
        Loading Green Points...
      </div>

      <template v-else>
        <!-- Summary cards -->
        <div class="grid grid-cols-1 sm:grid-cols-3 gap-4 mb-8 animate-enter-delay-1">
          <div class="bg-surface border border-hairline rounded-xl p-5">
            <div class="text-xs text-ink-muted">Available balance</div>
            <div class="text-3xl font-medium text-sage font-mono-tabular mt-2">{{ summary.balance }} pts</div>
          </div>
          <div class="bg-surface border border-hairline rounded-xl p-5">
            <div class="text-xs text-ink-muted">Verified reports</div>
            <div class="text-3xl font-medium text-ink font-mono-tabular mt-2">{{ summary.verifiedReports }}</div>
          </div>
          <div class="bg-surface border border-hairline rounded-xl p-5">
            <div class="text-xs text-ink-muted">Total net earned</div>
            <div class="text-3xl font-medium text-ink font-mono-tabular mt-2">{{ summary.netEarned }} pts</div>
          </div>
        </div>

        <!-- Coupons & Badges -->
        <div class="grid grid-cols-1 lg:grid-cols-12 gap-6 mb-8 animate-enter-delay-2">
          <section class="lg:col-span-8 bg-surface border border-hairline rounded-2xl p-6">
            <div class="flex items-center gap-2 mb-5">
              <Gift :size="17" :stroke-width="1.5" class="text-sage" />
              <h2 class="text-base font-medium text-ink">Redeem coupons</h2>
            </div>

            <div class="grid grid-cols-1 sm:grid-cols-3 gap-4">
              <div
                v-for="coupon in summary.coupons"
                :key="coupon.id"
                class="bg-surface-deep border border-hairline rounded-xl p-4 flex flex-col justify-between">
                <div>
                  <div class="text-sm font-medium text-ink">{{ coupon.name }}</div>
                  <p class="text-xs text-ink-muted mt-1 leading-relaxed">{{ coupon.description }}</p>
                </div>
                <div class="mt-4 pt-3 border-t border-hairline flex items-center justify-between gap-2">
                  <span class="text-sm font-medium text-sage font-mono-tabular">{{ coupon.cost }} pts</span>
                  <button
                    @click="redeem(coupon)"
                    :disabled="summary.balance < coupon.cost || redeemingId === coupon.id"
                    class="h-8 px-3 rounded-lg bg-[#164B35] hover:bg-[#113C2A] disabled:opacity-40 text-white text-xs font-medium transition-colors duration-150">
                    {{ redeemingId === coupon.id ? 'Redeeming...' : 'Redeem' }}
                  </button>
                </div>
              </div>
            </div>
          </section>

          <section class="lg:col-span-4 bg-surface border border-hairline rounded-2xl p-6">
            <div class="flex items-center gap-2 mb-5">
              <Award :size="17" :stroke-width="1.5" class="text-sage" />
              <h2 class="text-base font-medium text-ink">Badges</h2>
            </div>
            <div class="space-y-2.5">
              <div
                v-for="badge in summary.badges"
                :key="badge.id"
                class="flex items-center justify-between p-3 rounded-lg border"
                :class="badge.earned ? 'border-sage/30 bg-sage-muted/50' : 'border-hairline bg-surface-deep/50 opacity-65'">
                <div>
                  <div class="text-sm font-medium text-ink">{{ badge.name }}</div>
                  <div class="text-xs text-ink-muted">{{ badge.rule }}</div>
                </div>
                <span class="text-xs font-medium" :class="badge.earned ? 'text-sage' : 'text-ink-muted'">
                  {{ badge.earned ? 'Earned' : 'Locked' }}
                </span>
              </div>
            </div>
          </section>
        </div>

        <!-- My Coupons (Redemptions) -->
        <section class="bg-surface border border-hairline rounded-2xl p-6 mb-8">
          <div class="flex items-center gap-2 mb-4">
            <QrCode :size="17" :stroke-width="1.5" class="text-sage" />
            <h2 class="text-base font-medium text-ink">My redeemed coupons</h2>
          </div>

          <div v-if="summary.redemptions.length === 0" class="text-sm text-ink-muted py-6 text-center">
            No redeemed coupons yet
          </div>

          <div v-else class="overflow-x-auto">
            <table class="w-full text-left border-collapse">
              <thead>
                <tr class="border-b border-hairline text-xs text-ink-muted">
                  <th class="py-2.5 pr-4 font-medium">Coupon</th>
                  <th class="py-2.5 px-4 font-medium">Code</th>
                  <th class="py-2.5 px-4 font-medium">Cost</th>
                  <th class="py-2.5 px-4 font-medium">Status</th>
                  <th class="py-2.5 px-4 font-medium">Expires</th>
                  <th class="py-2.5 pl-4 font-medium text-right">QR</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="r in summary.redemptions" :key="r.id" class="border-b border-hairline last:border-b-0">
                  <td class="py-3 pr-4 text-sm text-ink">{{ r.couponName }}</td>
                  <td class="py-3 px-4 text-xs text-ink font-mono-tabular">{{ r.code }}</td>
                  <td class="py-3 px-4 text-xs text-ink-secondary font-mono-tabular">{{ r.cost }} pts</td>
                  <td class="py-3 px-4">
                    <span :class="redemptionBadge(r.status)" class="text-xs px-2 py-0.5 rounded border font-medium">
                      {{ redemptionLabel(r.status) }}
                    </span>
                  </td>
                  <td class="py-3 px-4 text-xs text-ink-muted font-mono-tabular">{{ formatDate(r.expiresAt) }}</td>
                  <td class="py-3 pl-4 text-right">
                    <button
                      v-if="r.status === 'ACTIVE'"
                      @click="openQr(r)"
                      class="h-7 px-2.5 rounded-md border border-hairline hover:border-sage/50 text-xs text-ink-secondary hover:text-sage transition-colors">
                      Show QR
                    </button>
                    <span v-else class="text-xs text-ink-muted">—</span>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>

        <!-- Monthly Leaderboard & Point Ledger -->
        <div class="grid grid-cols-1 lg:grid-cols-12 gap-6">
          <section class="lg:col-span-5 bg-surface border border-hairline rounded-2xl p-6">
            <div class="flex items-center justify-between mb-4">
              <div class="flex items-center gap-2">
                <Trophy :size="17" :stroke-width="1.5" class="text-sage" />
                <h2 class="text-base font-medium text-ink">Department leaderboard</h2>
              </div>
              <span class="text-xs text-ink-muted font-mono-tabular">{{ summary.leaderboard.yearMonth }}</span>
            </div>

            <div v-if="!summary.leaderboard.departments.length" class="text-sm text-ink-muted py-6 text-center">
              No points recorded this month
            </div>

            <div v-else class="space-y-4">
              <div v-for="dept in summary.leaderboard.departments" :key="dept.department" class="p-3.5 rounded-xl bg-surface-deep border border-hairline">
                <div class="flex items-center justify-between pb-2 mb-2 border-b border-hairline">
                  <span class="text-sm font-medium text-ink">{{ dept.department }}</span>
                  <span class="text-xs text-sage font-mono-tabular">{{ dept.totalPoints }} pts</span>
                </div>
                <div class="space-y-1.5">
                  <div v-for="(leader, idx) in dept.leaders" :key="idx" class="flex items-center justify-between text-xs">
                    <span class="text-ink-secondary">{{ idx + 1 }}. {{ leader.displayName }}</span>
                    <span class="text-ink font-mono-tabular">{{ leader.points }} pts</span>
                  </div>
                </div>
              </div>
            </div>
          </section>

          <section class="lg:col-span-7 bg-surface border border-hairline rounded-2xl p-6">
            <div class="flex items-center gap-2 mb-4">
              <History :size="17" :stroke-width="1.5" class="text-sage" />
              <h2 class="text-base font-medium text-ink">Points ledger</h2>
            </div>

            <div v-if="summary.history.length === 0" class="text-sm text-ink-muted py-6 text-center">
              No point transactions yet
            </div>

            <div v-else class="overflow-x-auto">
              <table class="w-full text-left border-collapse">
                <thead>
                  <tr class="border-b border-hairline text-xs text-ink-muted">
                    <th class="py-2.5 pr-4 font-medium">Description</th>
                    <th class="py-2.5 px-3 font-medium">Change</th>
                    <th class="py-2.5 px-3 font-medium">Balance</th>
                    <th class="py-2.5 pl-3 font-medium">Date</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="h in summary.history" :key="h.id" class="border-b border-hairline last:border-b-0">
                    <td class="py-3 pr-4 text-xs text-ink-secondary">{{ h.description }}</td>
                    <td class="py-3 px-3 text-xs font-mono-tabular font-medium" :class="h.delta >= 0 ? 'text-sage' : 'text-danger'">
                      {{ h.delta >= 0 ? `+${h.delta}` : h.delta }}
                    </td>
                    <td class="py-3 px-3 text-xs font-mono-tabular text-ink">{{ h.balanceAfter }}</td>
                    <td class="py-3 pl-3 text-xs font-mono-tabular text-ink-muted whitespace-nowrap">{{ formatDate(h.createdAt) }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </section>
        </div>
      </template>
    </main>

    <!-- QR Modal -->
    <div v-if="activeQr" class="fixed inset-0 z-50 bg-black/70 flex items-center justify-center p-4" @click.self="closeQr">
      <div class="w-full max-w-xs bg-surface border border-hairline rounded-2xl p-6 text-center">
        <div class="flex items-center justify-between mb-4">
          <h3 class="text-base font-medium text-ink">{{ activeQr.couponName }}</h3>
          <button @click="closeQr" class="text-ink-muted hover:text-ink"><X :size="18" :stroke-width="1.5" /></button>
        </div>
        <img v-if="qrDataUrl" :src="qrDataUrl" alt="Coupon QR code" class="mx-auto rounded-lg border border-hairline" />
        <div class="mt-4 text-lg font-mono-tabular font-medium text-sage tracking-wider">{{ activeQr.code }}</div>
        <p class="text-xs text-ink-muted mt-2">Show this code at the campus canteen before {{ formatDate(activeQr.expiresAt) }}</p>
      </div>
    </div>
  </div>
</template>
