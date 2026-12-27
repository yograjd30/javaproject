<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { AlertCircle, CheckCircle2, Shield, Truck, User } from 'lucide-vue-next'
import { API_BASE } from '../config.js'
import vidhanaSoudhaImg from '../assets/vidhana-soudha.jpg'

const router   = useRouter()
const username = ref('')
const password = ref('')
const role     = ref('USER')
const error    = ref('')
const success  = ref('')
const loading  = ref(false)

const roleOptions = [
  { value: 'USER', label: 'Citizen', icon: User },
  { value: 'WORKER', label: 'Crew', icon: Truck },
  { value: 'ADMIN', label: 'Admin', icon: Shield },
]

async function register() {
  error.value   = ''
  success.value = ''
  loading.value = true

  const res = await fetch(API_BASE + '/api/auth/register', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      username: username.value,
      password: password.value,
      role: role.value
    }),
    credentials: 'include',
  })

  loading.value = false
  const data = await res.json()

  if (res.ok) {
    success.value = data.message || 'Account created. Redirecting to sign in'
    setTimeout(() => router.push('/login'), 1500)
  } else {
    error.value = data.error || 'Registration failed'
  }
}
</script>

<template>
  <div class="min-h-screen relative flex flex-col justify-between bg-[#1B1E1D] overflow-hidden">
    <!-- Full-bleed Vidhana Soudha background -->
    <img
      :src="vidhanaSoudhaImg"
      alt="Vidhana Soudha, Bengaluru"
      class="absolute inset-0 w-full h-full object-cover object-[center_42%] pointer-events-none select-none" />
    <div class="absolute inset-0 bg-gradient-to-b from-[#0A1410]/55 via-[#0A1410]/15 to-[#0A1410]/65 pointer-events-none"></div>

    <!-- Top navigation with prominent EcoGrid logo + brand name -->
    <header class="relative z-10 px-6 sm:px-10 pt-5 flex items-center justify-between gap-4">
      <div class="flex items-center gap-3.5">
        <div class="w-11 h-11 rounded-xl bg-[#164B35] border border-white/30 shadow-lg flex items-center justify-center shrink-0">
          <svg width="24" height="24" viewBox="0 0 24 24" fill="none" aria-hidden="true">
            <rect x="3" y="3" width="7.5" height="7.5" rx="1.4" fill="#F7F6F2" />
            <rect x="13.5" y="3" width="7.5" height="7.5" rx="1.4" fill="#F7F6F2" fill-opacity="0.45" />
            <rect x="3" y="13.5" width="7.5" height="7.5" rx="1.4" fill="#F7F6F2" fill-opacity="0.45" />
            <rect x="13.5" y="13.5" width="7.5" height="7.5" rx="1.4" fill="#F7F6F2" />
          </svg>
        </div>
        <div class="leading-tight drop-shadow-[0_2px_8px_rgba(0,0,0,0.45)]">
          <div class="font-display text-2xl sm:text-3xl font-bold tracking-tight text-white">EcoGrid</div>
          <div class="text-[11px] font-medium text-white/90 tracking-wide">Bengaluru Smart Waste Operations</div>
        </div>
      </div>

      <RouterLink
        to="/login"
        class="h-9 px-4 rounded-lg bg-white/20 hover:bg-white/30 backdrop-blur-md border border-white/40 text-white text-xs font-medium inline-flex items-center transition-colors shadow-sm">
        Sign in
      </RouterLink>
    </header>

    <!-- Main area: liquid-glass sign-up card offset right so central dome remains visible -->
    <main class="relative z-10 flex-1 flex items-center justify-center lg:justify-end px-6 sm:px-10 lg:pr-14 py-6">
      <div
        class="w-full max-w-[390px] rounded-2xl p-6 sm:p-7 border border-white/55 shadow-[0_16px_48px_rgba(7,20,15,0.28)] animate-enter"
        style="background: rgba(255, 255, 255, 0.56); backdrop-filter: blur(18px) saturate(140%); -webkit-backdrop-filter: blur(18px) saturate(140%);">
        <h1 class="font-display text-xl font-bold tracking-tight text-[#111815]">Create account</h1>
        <p class="text-xs font-medium text-[#2A3631] mt-1 mb-5">Join the municipal waste operations network.</p>

        <div
          v-if="success"
          class="mb-4 p-2.5 rounded-lg bg-[#E3F2EA]/90 border border-[#166544]/40 text-[#104D33] text-xs font-medium flex items-center gap-2">
          <CheckCircle2 :size="15" class="shrink-0" />
          <span>{{ success }}</span>
        </div>

        <div
          v-if="error"
          class="mb-4 p-2.5 rounded-lg bg-[#FCEAE6]/90 border border-[#C86B55]/50 text-[#9B3B28] text-xs font-medium flex items-center gap-2">
          <AlertCircle :size="15" class="shrink-0" />
          <span>{{ error }}</span>
        </div>

        <form @submit.prevent="register" class="space-y-3.5">
          <div>
            <label for="reg-username" class="text-xs font-semibold text-[#18221D] mb-1 block">Username</label>
            <input
              id="reg-username"
              v-model="username"
              type="text"
              placeholder="Choose a username"
              class="w-full h-10 bg-white/75 border border-white/70 text-[#111815] text-sm rounded-lg px-3 focus:outline-none focus:bg-white focus:border-[#164B35] placeholder-[#5F6C66] transition-colors" />
          </div>

          <div>
            <label for="reg-password" class="text-xs font-semibold text-[#18221D] mb-1 block">Password</label>
            <input
              id="reg-password"
              v-model="password"
              type="password"
              placeholder="Create a password"
              class="w-full h-10 bg-white/75 border border-white/70 text-[#111815] text-sm rounded-lg px-3 focus:outline-none focus:bg-white focus:border-[#164B35] placeholder-[#5F6C66] transition-colors" />
          </div>

          <div>
            <span class="text-xs font-semibold text-[#18221D] mb-1 block">Role</span>
            <div class="grid grid-cols-3 gap-2">
              <button
                v-for="r in roleOptions"
                :key="r.value"
                type="button"
                @click="role = r.value"
                :class="role === r.value
                  ? 'bg-[#164B35] text-white border-[#164B35]'
                  : 'bg-white/65 text-[#18221D] border-white/70 hover:bg-white/90'"
                class="h-9 inline-flex items-center justify-center gap-1.5 rounded-lg border text-xs font-medium transition-colors">
                <component :is="r.icon" :size="14" />
                <span>{{ r.label }}</span>
              </button>
            </div>
          </div>

          <button
            type="submit"
            :disabled="loading"
            class="w-full h-10 mt-1 bg-[#164B35] hover:bg-[#113C2A] disabled:opacity-50 text-white text-sm font-semibold rounded-lg transition-colors shadow-sm">
            {{ loading ? 'Creating account...' : 'Create account' }}
          </button>
        </form>

        <p class="text-xs font-medium text-[#2A3631] mt-5 text-center">
          Already registered?
          <RouterLink to="/login" class="text-[#164B35] font-semibold hover:underline underline-offset-4 ml-1">
            Sign in
          </RouterLink>
        </p>
      </div>
    </main>

    <!-- Minimal footer -->
    <footer class="relative z-10 px-6 sm:px-10 py-3.5 flex flex-wrap items-center justify-between gap-2 text-xs text-white/85 drop-shadow-[0_1px_4px_rgba(0,0,0,0.6)]">
      <span>Vidhana Soudha · Bengaluru</span>
      <span class="font-mono-tabular">12.9716° N, 77.5946° E</span>
    </footer>
  </div>
</template>
