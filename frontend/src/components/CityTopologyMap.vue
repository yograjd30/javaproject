<script setup>
import { ref, computed } from 'vue'
import { Navigation, X, GitBranch } from 'lucide-vue-next'

const props = defineProps({
  bins:            { type: Array, default: () => [] },
  complaints:      { type: Array, default: () => [] },
  workers:         { type: Array, default: () => [] },
  workerLocations: { type: Array, default: () => [] },
})

const emit = defineEmits(['assign-worker'])

const selectedId     = ref('BIN-101')
const selectedWorker = ref('')

// Exact 8-node coordinates & link graph from yograjd30/citysync IsometricMap.jsx
const NODE_LAYOUT = [
  { x: 260, y: 55,  zoneId: 'BIN-101', label: 'MG Road',      type: 'transit_commercial', match: ['mg road', 'BIN-101'] },
  { x: 100, y: 105, zoneId: 'BIN-106', label: 'Malleshwaram', type: 'heritage_mixed',     match: ['malleshwaram', 'BIN-106'] },
  { x: 420, y: 105, zoneId: 'BIN-103', label: 'Indiranagar',  type: 'commercial_core',    match: ['indiranagar', 'BIN-103'] },
  { x: 260, y: 175, zoneId: 'BIN-105', label: 'Cubbon Park',  type: 'civic_park',         match: ['cubbon', 'BIN-105'] },
  { x: 90,  y: 265, zoneId: 'jayanagar', label: 'Jayanagar',  type: 'residential_market', match: ['jayanagar'] },
  { x: 260, y: 275, zoneId: 'BIN-102', label: 'Koramangala',  type: 'high_density',       match: ['koramangala', 'BIN-102'] },
  { x: 430, y: 265, zoneId: 'whitefield', label: 'Whitefield', type: 'tech_corridor',     match: ['whitefield'] },
  { x: 260, y: 375, zoneId: 'BIN-104', label: 'HSR Layout',   type: 'residential_south',  match: ['hsr', 'BIN-104'] },
]

const LINKS = [
  [0, 1], [0, 3], [0, 2],
  [1, 3], [1, 4],
  [2, 3], [2, 6],
  [3, 4], [3, 5], [3, 6],
  [4, 5], [4, 7],
  [5, 7], [5, 6],
  [6, 7],
]

function getStressColor(stress) {
  if (stress >= 70) return '#ef4444' // Red
  if (stress >= 40) return '#f59e0b' // Amber
  return '#10b981' // Green
}

const nodes = computed(() => {
  return NODE_LAYOUT.map((slot) => {
    const matchedBin = props.bins.find(b =>
      slot.match.some(m =>
        (b.binId || '').toLowerCase() === m.toLowerCase() ||
        (b.binName || '').toLowerCase().includes(m.toLowerCase())
      )
    )
    const matchedComplaints = props.complaints.filter(c =>
      c.status !== 'CLEANED' && c.status !== 'REJECTED' &&
      slot.match.some(m => (c.location || '').toLowerCase().includes(m.toLowerCase()))
    )

    const fillPct = matchedBin
      ? Math.round(Number(matchedBin.currentFill || 0))
      : (matchedComplaints.length > 0 ? 48 : 18)
    const reportScore = Math.min(100, matchedComplaints.length * 40)
    const riskScore = matchedBin?.overflowSoon
      ? 90
      : matchedBin?.ratePerHour
        ? Math.min(100, Math.round(Number(matchedBin.ratePerHour) * 8))
        : Math.round(fillPct * 0.6)
    const avgStress = Math.round((fillPct + reportScore + riskScore) / 3)

    return {
      id: matchedBin?.binId || slot.zoneId,
      x: slot.x,
      y: slot.y,
      name: matchedBin?.binName || slot.label,
      shortName: (matchedBin?.binName || slot.label).split(' ')[0],
      type: slot.type,
      bin: matchedBin || null,
      openCount: matchedComplaints.length,
      fillPct,
      reportScore,
      riskScore,
      avgStress,
      color: getStressColor(avgStress),
    }
  })
})

const selectedNode = computed(() => {
  return nodes.value.find(n => n.id === selectedId.value) || nodes.value[0] || null
})

function selectNode(node) {
  selectedId.value = node.id
  selectedWorker.value = ''
}

function assignFromPanel() {
  if (!selectedNode.value?.bin || !selectedWorker.value) return
  emit('assign-worker', { bin: selectedNode.value.bin, workerName: selectedWorker.value })
  selectedWorker.value = ''
}
</script>

<template>
  <div class="grid grid-cols-1 lg:grid-cols-12 gap-4 items-stretch">
    <!-- Exact citysync IsometricMap GlassCard -->
    <section
      class="lg:col-span-8 bg-[#11141c] border border-white/[0.08] shadow-[inset_0_1px_0_rgba(255,255,255,0.03)] rounded-xl p-4 flex flex-col min-h-[480px]">
      <div class="flex flex-wrap items-center justify-between gap-3 pb-3 border-b border-white/[0.08]">
        <div>
          <h3 class="text-xs font-semibold text-[#f0f2f7]">
            Metropolitan Topology (8 Sectors)
          </h3>
          <p class="text-[11px] text-[#7a8296] font-mono-tabular mt-0.5">
            Coupled dependency graph • Click node to inspect
          </p>
        </div>

        <div class="flex items-center gap-4 text-[11px] font-mono-tabular text-[#a3a9b8]">
          <span class="flex items-center gap-1.5">
            <span class="w-1.5 h-1.5 rounded-full bg-emerald-500"></span> &lt;40% Nominal
          </span>
          <span class="flex items-center gap-1.5">
            <span class="w-1.5 h-1.5 rounded-full bg-amber-500"></span> 40–70% Warning
          </span>
          <span class="flex items-center gap-1.5">
            <span class="w-1.5 h-1.5 rounded-full bg-rose-500"></span> &gt;70% Critical
          </span>
        </div>
      </div>

      <!-- Exact SVG Canvas -->
      <div class="relative flex-1 w-full flex items-center justify-center p-2">
        <svg viewBox="0 0 540 430" class="w-full h-full max-h-[430px] select-none">
          <defs>
            <pattern id="citysync-exact-grid" width="28" height="28" patternUnits="userSpaceOnUse">
              <path d="M 28 0 L 0 0 0 28" fill="none" stroke="rgba(255, 255, 255, 0.018)" stroke-width="1" />
            </pattern>
          </defs>
          <rect width="100%" height="100%" fill="url(#citysync-exact-grid)" />

          <!-- Adjacency Links -->
          <g class="links">
            <template v-for="([a, b], idx) in LINKS" :key="idx">
              <line
                :x1="nodes[a].x"
                :y1="nodes[a].y"
                :x2="nodes[b].x"
                :y2="nodes[b].y"
                :stroke="(nodes[a].avgStress > 60 || nodes[b].avgStress > 60) ? 'rgba(239, 68, 68, 0.5)' : 'rgba(255, 255, 255, 0.07)'"
                :stroke-width="(nodes[a].avgStress > 60 || nodes[b].avgStress > 60) ? 1.5 : 1"
                :stroke-dasharray="(nodes[a].avgStress > 60 || nodes[b].avgStress > 60) ? '3,3' : 'none'" />
              <circle
                v-if="nodes[a].avgStress > 60 || nodes[b].avgStress > 60"
                :cx="(nodes[a].x + nodes[b].x) / 2"
                :cy="(nodes[a].y + nodes[b].y) / 2"
                r="2"
                fill="#ef4444" />
            </template>
          </g>

          <!-- 8 Zone Nodes (exact r=32, 3 mini bars, rim arc) -->
          <g
            v-for="node in nodes"
            :key="node.id"
            :transform="`translate(${node.x}, ${node.y})`"
            @click="selectNode(node)"
            class="cursor-pointer group">
            <!-- Selection Ring -->
            <circle
              v-if="selectedNode && selectedNode.id === node.id"
              r="40"
              fill="none"
              stroke="rgba(255, 255, 255, 0.3)"
              stroke-width="1"
              stroke-dasharray="3,3" />

            <!-- Base Plate -->
            <circle
              r="32"
              fill="#0e111a"
              :stroke="selectedNode && selectedNode.id === node.id ? '#ffffff' : 'rgba(255, 255, 255, 0.1)'"
              :stroke-width="selectedNode && selectedNode.id === node.id ? 1.5 : 1"
              class="transition-colors duration-150" />

            <!-- Status Rim Arc Indicator -->
            <circle
              r="32"
              fill="none"
              :stroke="node.color"
              stroke-width="2"
              :stroke-dasharray="`${(node.avgStress / 100) * 201} 201`"
              stroke-linecap="round"
              transform="rotate(-90)" />

            <!-- Label -->
            <text
              y="-11"
              text-anchor="middle"
              fill="#f0f2f7"
              font-size="9.5"
              font-weight="500"
              font-family="Inter, IBM Plex Sans, -apple-system, sans-serif">
              {{ node.shortName }}
            </text>

            <!-- 3 Mini System Indicator Bars -->
            <g transform="translate(-15, 1)">
              <rect x="0" y="0" width="7" height="12" rx="1" fill="rgba(255, 255, 255, 0.05)" />
              <rect
                x="0"
                :y="12 - (node.fillPct / 100) * 12"
                width="7"
                :height="(node.fillPct / 100) * 12"
                rx="1"
                :fill="getStressColor(node.fillPct)" />

              <rect x="11.5" y="0" width="7" height="12" rx="1" fill="rgba(255, 255, 255, 0.05)" />
              <rect
                x="11.5"
                :y="12 - (node.reportScore / 100) * 12"
                width="7"
                :height="(node.reportScore / 100) * 12"
                rx="1"
                :fill="getStressColor(node.reportScore)" />

              <rect x="23" y="0" width="7" height="12" rx="1" fill="rgba(255, 255, 255, 0.05)" />
              <rect
                x="23"
                :y="12 - (node.riskScore / 100) * 12"
                width="7"
                :height="(node.riskScore / 100) * 12"
                rx="1"
                :fill="getStressColor(node.riskScore)" />
            </g>

            <!-- Tabular Stress Readout -->
            <text
              y="22"
              text-anchor="middle"
              :fill="node.color"
              font-size="8.5"
              font-weight="600"
              font-family="monospace">
              {{ node.avgStress }}%
            </text>
          </g>
        </svg>
      </div>
    </section>

    <!-- Exact citysync ZoneDetailPane GlassCard -->
    <aside
      v-if="selectedNode"
      class="lg:col-span-4 bg-[#11141c] border border-white/[0.08] shadow-[inset_0_1px_0_rgba(255,255,255,0.03)] rounded-xl p-4 flex flex-col gap-3.5">
      <!-- Header -->
      <div class="flex items-start justify-between pb-2.5 border-b border-white/[0.08]">
        <div>
          <div class="flex items-center gap-2">
            <h3 class="text-sm font-semibold text-[#f0f2f7]">{{ selectedNode.name }}</h3>
            <span class="text-[10px] font-mono-tabular px-1.5 py-0.5 rounded bg-amber-500/15 text-amber-400 border border-amber-500/25">
              Simulated
            </span>
          </div>
          <div class="flex items-center gap-2 text-[11px] text-[#7a8296] font-mono-tabular mt-0.5">
            <span>{{ selectedNode.bin ? selectedNode.bin.binId : 'Zone sector' }}</span>
            <span>•</span>
            <span class="capitalize">{{ selectedNode.type.replace('_', ' ') }}</span>
          </div>
        </div>
        <button
          @click="selectedId = null"
          class="p-1 rounded text-[#7a8296] hover:text-[#f0f2f7]">
          <X :size="16" :stroke-width="1.5" />
        </button>
      </div>

      <!-- 3 Waste Systems Grid (matches citysync Traffic / Electricity / Water grid) -->
      <div class="grid grid-cols-3 gap-2.5">
        <div class="p-2.5 rounded-lg bg-[#1a1e28] border border-white/[0.08] flex flex-col justify-between">
          <div class="text-[11px] font-medium text-[#a3a9b8]">Bin Fill</div>
          <div class="mt-2">
            <div class="text-xl font-semibold tabular-nums text-[#f0f2f7]">{{ selectedNode.fillPct }}%</div>
            <div class="text-[10px] text-[#7a8296] font-mono-tabular mt-0.5">
              {{ selectedNode.bin?.ratePerHour != null ? `${selectedNode.bin.ratePerHour}%/hr` : 'no trend' }}
            </div>
          </div>
        </div>

        <div class="p-2.5 rounded-lg bg-[#1a1e28] border border-white/[0.08] flex flex-col justify-between">
          <div class="text-[11px] font-medium text-[#a3a9b8]">Reports</div>
          <div class="mt-2">
            <div class="text-xl font-semibold tabular-nums text-[#f0f2f7]">{{ selectedNode.openCount }}</div>
            <div class="text-[10px] text-[#7a8296] font-mono-tabular mt-0.5">open tasks</div>
          </div>
        </div>

        <div class="p-2.5 rounded-lg bg-[#1a1e28] border border-white/[0.08] flex flex-col justify-between">
          <div class="text-[11px] font-medium text-[#a3a9b8]">Risk</div>
          <div class="mt-2">
            <div class="text-xl font-semibold tabular-nums" :style="{ color: getStressColor(selectedNode.riskScore) }">
              {{ selectedNode.riskScore }}%
            </div>
            <div class="text-[10px] text-[#7a8296] font-mono-tabular mt-0.5">overflow</div>
          </div>
        </div>
      </div>

      <!-- Direct Causal Coupling / Dispatch Trace -->
      <div class="p-3 rounded-lg bg-[#1a1e28] border border-white/[0.08] text-xs space-y-1.5">
        <div class="flex items-center justify-between font-mono-tabular text-[11px] text-[#a3a9b8] font-semibold">
          <span class="flex items-center gap-1.5">
            <GitBranch :size="14" :stroke-width="1.5" class="text-cyan-400" />
            <span>Direct Operational State</span>
          </span>
          <span class="text-[10px] text-[#7a8296]">Live Telemetry</span>
        </div>

        <div class="space-y-1 text-[11px] text-[#a3a9b8]">
          <div class="flex items-center gap-2">
            <span class="text-amber-400">←</span>
            <span>Waste type: {{ selectedNode.bin?.wasteType || 'MIXED' }}</span>
          </div>
          <div class="flex items-center gap-2">
            <span class="text-rose-400">→</span>
            <span>Forecast: {{ selectedNode.bin?.predictionLabel || 'not enough data' }}</span>
          </div>
          <div class="flex items-center gap-2">
            <span class="text-emerald-400">•</span>
            <span>{{ workerLocations.length }} active crews online</span>
          </div>
        </div>
      </div>

      <!-- Dispatch control -->
      <div v-if="selectedNode.bin" class="mt-auto pt-3 border-t border-white/[0.08] flex gap-2">
        <select
          v-model="selectedWorker"
          class="flex-1 h-8 bg-[#0e111a] border border-white/[0.1] text-[#f0f2f7] text-xs rounded-lg px-2 focus:outline-none focus:border-emerald-500">
          <option value="">Select worker...</option>
          <option v-for="w in workers" :key="w.id" :value="w.username">{{ w.username }}</option>
        </select>
        <button
          @click="assignFromPanel"
          :disabled="!selectedWorker"
          class="h-8 px-3 rounded-lg bg-[#f0f2f7] hover:bg-white disabled:opacity-40 text-[#0b0d14] text-xs font-medium inline-flex items-center gap-1 whitespace-nowrap">
          <Navigation :size="12" :stroke-width="1.5" />
          <span>Assign</span>
        </button>
      </div>
    </aside>
  </div>
</template>
