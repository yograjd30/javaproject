<script setup>
import { computed } from 'vue'
import { ArrowUpRight, AlertTriangle, CheckCircle2 } from 'lucide-vue-next'

const props = defineProps({
  complaints: { type: Array, default: () => [] },
  bins:       { type: Array, default: () => [] },
})

const emit = defineEmits(['navigate'])

const total = computed(() => props.complaints.length)
const cleaned = computed(() => props.complaints.filter(c => c.status === 'CLEANED').length)
const assigned = computed(() => props.complaints.filter(c => c.status === 'ASSIGNED').length)
const pending = computed(() => props.complaints.filter(c => c.status === 'NEW').length)
const resolutionRate = computed(() => (total.value ? Math.round((cleaned.value / total.value) * 100) : 0))

const ringRadius = 38
const ringCircumference = 2 * Math.PI * ringRadius
const ringOffset = computed(() => ringCircumference - (resolutionRate.value / 100) * ringCircumference)

// Multi-hued waste stream composition (steel blue, forest green, amber, terracotta, charcoal)
const streamStats = computed(() => {
  const counts = {}
  for (const c of props.complaints) {
    const key = (c.wasteType || 'MIXED').toUpperCase()
    counts[key] = (counts[key] || 0) + 1
  }
  const palette = {
    ORGANIC:      '#166544',
    PLASTIC:      '#2E6F9E',
    MIXED:        '#6D7973',
    E_WASTE:      '#D99B55',
    CONSTRUCTION: '#8C6D53',
    MEDICAL:      '#C85A44',
    HAZARDOUS:    '#C85A44',
  }
  return Object.entries(counts)
    .map(([label, count]) => ({
      label: label.replace('_', ' '),
      count,
      pct: total.value ? Math.round((count / total.value) * 100) : 0,
      color: palette[label] || '#547C9B',
    }))
    .sort((a, b) => b.count - a.count)
    .slice(0, 5)
})

const avgFill = computed(() => {
  if (!props.bins.length) return 0
  return Math.round(props.bins.reduce((s, b) => s + Number(b.currentFill || 0), 0) / props.bins.length)
})
const criticalBins = computed(() => props.bins.filter(b => Number(b.currentFill || 0) > 80).length)
</script>

<template>
  <div class="grid grid-cols-1 lg:grid-cols-12 gap-4">
    <!-- Resolution Rate Panel -->
    <div class="eg-card p-5 lg:col-span-4 flex flex-col justify-between">
      <div class="flex items-start justify-between gap-2">
        <div>
          <h3 class="text-sm font-semibold text-ink">Resolution status</h3>
          <p class="text-xs text-ink-muted mt-0.5">Live complaint closure ratio</p>
        </div>
        <button
          @click="emit('navigate', 'complaints')"
          class="text-xs font-medium text-slate-blue hover:underline inline-flex items-center gap-0.5">
          <span>Queue</span>
          <ArrowUpRight :size="13" />
        </button>
      </div>

      <div class="flex items-center gap-5 my-5">
        <div class="relative w-24 h-24 shrink-0">
          <svg class="w-24 h-24 -rotate-90" viewBox="0 0 96 96">
            <circle cx="48" cy="48" :r="ringRadius" fill="none" stroke="var(--eg-surface-raised)" stroke-width="8" />
            <circle
              cx="48"
              cy="48"
              :r="ringRadius"
              fill="none"
              stroke="var(--eg-sage)"
              stroke-width="8"
              stroke-linecap="round"
              :stroke-dasharray="ringCircumference"
              :stroke-dashoffset="ringOffset"
              class="transition-all duration-500 ease-out" />
          </svg>
          <div class="absolute inset-0 flex items-center justify-center">
            <span class="text-lg font-semibold font-mono-tabular text-ink">{{ resolutionRate }}%</span>
          </div>
        </div>

        <div class="flex-1 space-y-2 text-xs">
          <div class="flex items-center justify-between">
            <span class="flex items-center gap-2 text-ink-secondary"><span class="w-2 h-2 rounded-sm bg-sage"></span>Cleaned</span>
            <span class="font-mono-tabular font-medium text-ink">{{ cleaned }}</span>
          </div>
          <div class="flex items-center justify-between">
            <span class="flex items-center gap-2 text-ink-secondary"><span class="w-2 h-2 rounded-sm bg-slate-blue"></span>Assigned</span>
            <span class="font-mono-tabular font-medium text-ink">{{ assigned }}</span>
          </div>
          <div class="flex items-center justify-between">
            <span class="flex items-center gap-2 text-ink-secondary"><span class="w-2 h-2 rounded-sm bg-[#D99B55]"></span>New</span>
            <span class="font-mono-tabular font-medium text-ink">{{ pending }}</span>
          </div>
        </div>
      </div>

      <div class="pt-3 border-t border-hairline flex items-center justify-between text-xs text-ink-muted">
        <span>Total logged</span>
        <span class="font-mono-tabular font-medium text-ink">{{ total }} reports</span>
      </div>
    </div>

    <!-- Waste Stream Mix (multi-color categorical bars) -->
    <div class="eg-card p-5 lg:col-span-4 flex flex-col justify-between">
      <div class="mb-4">
        <h3 class="text-sm font-semibold text-ink">Waste stream mix</h3>
        <p class="text-xs text-ink-muted mt-0.5">Distribution across reported categories</p>
      </div>

      <div v-if="streamStats.length === 0" class="flex-1 flex items-center justify-center py-6 text-xs text-ink-muted">
        No categorized reports available.
      </div>
      <div v-else class="space-y-3 flex-1">
        <div v-for="row in streamStats" :key="row.label">
          <div class="flex items-center justify-between text-xs mb-1">
            <span class="font-medium text-ink capitalize">{{ row.label.toLowerCase() }}</span>
            <span class="font-mono-tabular text-ink-muted">{{ row.count }} ({{ row.pct }}%)</span>
          </div>
          <div class="h-1.5 rounded-sm bg-surface-raised overflow-hidden">
            <div
              class="h-full rounded-sm transition-all duration-500 ease-out"
              :style="{ width: `${Math.max(4, row.pct)}%`, backgroundColor: row.color }"></div>
          </div>
        </div>
      </div>

      <div class="pt-3 mt-4 border-t border-hairline flex items-center justify-between text-xs text-ink-muted">
        <span>Streams tracked</span>
        <span class="font-mono-tabular font-medium text-ink">{{ streamStats.length }}</span>
      </div>
    </div>

    <!-- Smart Bin Capacity Profile (steel blue / amber / terracotta) -->
    <div class="eg-card p-5 lg:col-span-4 flex flex-col justify-between">
      <div class="flex items-start justify-between gap-2 mb-3">
        <div>
          <div class="flex items-center gap-2">
            <h3 class="text-sm font-semibold text-ink">Bin capacity</h3>
            <span class="text-[10px] px-1.5 py-0.5 rounded bg-amber-muted text-amber font-medium">Simulated</span>
          </div>
          <p class="text-xs text-ink-muted mt-0.5">Bengaluru zone fill profile</p>
        </div>
        <button
          @click="emit('navigate', 'prediction')"
          class="text-xs font-medium text-slate-blue hover:underline inline-flex items-center gap-0.5">
          <span>Forecast</span>
          <ArrowUpRight :size="13" />
        </button>
      </div>

      <div v-if="bins.length === 0" class="flex-1 flex items-center justify-center py-6 text-xs text-ink-muted">
        No bin telemetry loaded.
      </div>
      <div v-else class="flex items-end gap-2 h-28 pt-3 pb-1">
        <div
          v-for="b in bins.slice(0, 8)"
          :key="b.binId"
          class="flex-1 flex flex-col items-center gap-1.5 h-full justify-end">
          <span class="text-[9px] font-mono-tabular text-ink-muted">
            {{ Math.round(b.currentFill || 0) }}%
          </span>
          <div class="w-full rounded-t-sm bg-surface-raised overflow-hidden h-full flex items-end">
            <div
              class="w-full rounded-t-sm transition-all duration-500 ease-out"
              :style="{
                height: `${Math.max(8, Math.min(100, b.currentFill || 0))}%`,
                backgroundColor: (b.currentFill || 0) > 80 ? '#C85A44' : (b.currentFill || 0) >= 50 ? '#D99B55' : '#2E6F9E',
              }"></div>
          </div>
          <span class="text-[9px] font-mono-tabular text-ink-muted truncate max-w-full">
            {{ (b.binName || b.binId).split(' ')[0].slice(0, 4) }}
          </span>
        </div>
      </div>

      <div class="pt-3 mt-3 border-t border-hairline flex items-center justify-between text-xs">
        <span class="text-ink-muted">Avg fill: <span class="font-mono-tabular text-ink font-medium">{{ avgFill }}%</span></span>
        <span class="inline-flex items-center gap-1 font-mono-tabular font-medium" :class="criticalBins > 0 ? 'text-danger' : 'text-slate-blue'">
          <AlertTriangle v-if="criticalBins > 0" :size="12" />
          <CheckCircle2 v-else :size="12" />
          {{ criticalBins > 0 ? `${criticalBins} critical` : 'Nominal' }}
        </span>
      </div>
    </div>
  </div>
</template>
