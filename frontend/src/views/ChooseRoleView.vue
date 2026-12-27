<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { AlertCircle, ArrowRight, Shield, Truck, User } from 'lucide-vue-next'
import { fetchUser, user } from '../composables/useUser.js'
import { API_BASE } from '../config.js'

const router   = useRouter()
const selected = ref('USER')
const loading  = ref(false)
const error    = ref('')

async function submitRole() {
  loading.value = true
  error.value   = ''

  const res = await fetch(API_BASE + '/api/auth/choose-role', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ role: selected.value }),
    credentials: 'include',
  })

  loading.value = false

  if (res.ok) {
    await fetchUser()
    if (user.role === 'ADMIN')       router.push('/admin')
    else if (user.role === 'WORKER') router.push('/worker')
    else                             router.push('/')
  } else {
    error.value = 'Something went wrong. Please try again.'
  }
}

const roles = [
  { value: 'USER',   icon: User,   label: 'Citizen', desc: 'Report waste issues in your area' },
  { value: 'WORKER', icon: Truck,  label: 'Crew',    desc: 'Handle assigned cleaning tasks' },
  { value: 'ADMIN',  icon: Shield, label: 'Admin',   desc: 'Manage complaints and crews' },
]
</script>

<template>
  <div class="min-h-screen bg-canvas flex items-center justify-center p-6">
    <div class="w-full max-w-lg bg-surface rounded-2xl p-8 border border-hairline animate-enter">
      <div class="flex items-center gap-2.5 mb-8">
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" aria-hidden="true">
          <rect x="2" y="2" width="8" height="8" rx="2" fill="#34d399" />
          <rect x="14" y="2" width="8" height="8" rx="2" fill="#34d399" fill-opacity="0.35" />
          <rect x="2" y="14" width="8" height="8" rx="2" fill="#34d399" fill-opacity="0.35" />
          <rect x="14" y="14" width="8" height="8" rx="2" fill="#34d399" />
        </svg>
        <span class="text-base font-medium tracking-tight text-ink">EcoGrid</span>
      </div>

      <h1 class="text-2xl font-medium tracking-tight text-ink">Select your role</h1>
      <p class="text-sm text-ink-secondary mt-1.5 mb-6">Choose how you will use the dispatch platform</p>

      <div
        v-if="error"
        class="mb-5 p-3 rounded-lg bg-danger-muted border border-danger/30 text-danger text-sm flex items-center gap-2">
        <AlertCircle :size="16" :stroke-width="1.5" class="shrink-0" />
        <span>{{ error }}</span>
      </div>

      <div class="grid grid-cols-1 sm:grid-cols-3 gap-3 mb-6">
        <button
          v-for="r in roles"
          :key="r.value"
          @click="selected = r.value"
          :class="selected === r.value
            ? 'border-sage/60 bg-surface-raised text-ink'
            : 'border-hairline bg-surface-deep text-ink-secondary hover:border-hairline-strong'"
          class="flex flex-col items-start text-left gap-2 p-4 rounded-xl border transition-colors duration-150">
          <component
            :is="r.icon"
            :size="18"
            :stroke-width="1.5"
            :class="selected === r.value ? 'text-sage' : 'text-ink-muted'" />
          <span class="font-medium text-sm text-ink mt-1">{{ r.label }}</span>
          <span class="text-xs text-ink-muted leading-snug">{{ r.desc }}</span>
        </button>
      </div>

      <button
        @click="submitRole"
        :disabled="loading"
        class="w-full h-11 inline-flex items-center justify-center gap-2 bg-[#164B35] hover:bg-[#113C2A] disabled:opacity-50 text-white text-sm font-medium rounded-lg transition-colors duration-150 active:scale-[0.99]">
        <span>{{ loading ? 'Saving...' : 'Continue' }}</span>
        <ArrowRight v-if="!loading" :size="16" :stroke-width="1.5" />
      </button>

      <p class="text-xs text-ink-muted mt-4">
        Role changes after onboarding require an administrator
      </p>
    </div>
  </div>
</template>
