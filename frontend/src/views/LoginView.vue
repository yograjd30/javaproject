<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { AlertCircle, ArrowRight, Eye, EyeOff } from 'lucide-vue-next'
import { fetchUser } from '../composables/useUser.js'
import { API_BASE } from '../config.js'
import vidhanaSoudhaImg from '../assets/vidhana-soudha.jpg'

const router       = useRouter()
const username     = ref('')
const password     = ref('')
const showPassword = ref(false)
const error        = ref('')
const loading      = ref(false)

const googleLoginUrl = `${API_BASE || ''}/oauth2/authorization/google`

async function login() {
  error.value   = ''
  loading.value = true

  const body = new URLSearchParams({ username: username.value, password: password.value })

  const res = await fetch(API_BASE + '/api/auth/login', {
    method: 'POST',
    body,
    credentials: 'include',
  })

  loading.value = false

  if (res.ok) {
    await fetchUser()
    const { user } = await import('../composables/useUser.js')
    if (user.role === 'ADMIN')        router.push('/admin')
    else if (user.role === 'WORKER')  router.push('/worker')
    else if (user.role === 'CANTEEN') router.push('/canteen')
    else if (user.role === 'PENDING') router.push('/choose-role')
    else                              router.push('/')
  } else {
    try {
      const data = await res.json()
      error.value = data.error || 'Invalid username or password'
    } catch {
      error.value = 'Invalid username or password'
    }
  }
}

function fillDemo(user, pass) {
  username.value = user
  password.value = pass
}
</script>

<template>
  <div class="min-h-screen relative flex flex-col justify-between bg-[#1B1E1D] overflow-hidden">
    <!-- Full-bleed Vidhana Soudha background -->
    <img
      :src="vidhanaSoudhaImg"
      alt="Vidhana Soudha, Bengaluru"
      class="absolute inset-0 w-full h-full object-cover object-[center_42%] pointer-events-none select-none" />
    <!-- Subtle top-to-bottom scrim keeps the building bright and legible -->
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
        to="/register"
        class="h-9 px-4 rounded-lg bg-white/20 hover:bg-white/30 backdrop-blur-md border border-white/40 text-white text-xs font-medium inline-flex items-center transition-colors shadow-sm">
        Create account
      </RouterLink>
    </header>

    <!-- Main area: liquid-glass sign-in card positioned cleanly without blocking the full dome -->
    <main class="relative z-10 flex-1 flex items-center justify-center lg:justify-end px-6 sm:px-10 lg:pr-14 py-6">
      <div
        class="w-full max-w-[380px] rounded-2xl p-6 sm:p-7 border border-white/55 shadow-[0_16px_48px_rgba(7,20,15,0.28)] animate-enter"
        style="background: rgba(255, 255, 255, 0.56); backdrop-filter: blur(18px) saturate(140%); -webkit-backdrop-filter: blur(18px) saturate(140%);">
        <h2 class="font-display text-xl font-bold tracking-tight text-[#111815]">Sign in</h2>
        <p class="text-xs font-medium text-[#2A3631] mt-1">Access your municipal operations portal.</p>

        <div
          v-if="error"
          class="mt-4 p-2.5 rounded-lg bg-[#FCEAE6]/90 border border-[#C86B55]/50 text-[#9B3B28] text-xs font-medium flex items-center gap-2">
          <AlertCircle :size="15" class="shrink-0" />
          <span>{{ error }}</span>
        </div>

        <form @submit.prevent="login" class="mt-5 space-y-3.5">
          <div>
            <label for="username" class="text-xs font-semibold text-[#18221D] mb-1 block">Username or email</label>
            <input
              id="username"
              v-model="username"
              type="text"
              autocomplete="username"
              placeholder="admin"
              class="w-full h-10 bg-white/75 border border-white/70 text-[#111815] text-sm rounded-lg px-3 focus:outline-none focus:bg-white focus:border-[#164B35] placeholder-[#5F6C66] transition-colors" />
          </div>

          <div>
            <label for="password" class="text-xs font-semibold text-[#18221D] mb-1 block">Password</label>
            <div class="relative">
              <input
                id="password"
                v-model="password"
                :type="showPassword ? 'text' : 'password'"
                autocomplete="current-password"
                placeholder="Enter password"
                class="w-full h-10 bg-white/75 border border-white/70 text-[#111815] text-sm rounded-lg pl-3 pr-10 focus:outline-none focus:bg-white focus:border-[#164B35] placeholder-[#5F6C66] transition-colors" />
              <button
                type="button"
                @click="showPassword = !showPassword"
                class="absolute right-0 top-0 h-10 w-10 inline-flex items-center justify-center text-[#3D4A44] hover:text-[#111815] transition-colors"
                :aria-label="showPassword ? 'Hide password' : 'Show password'">
                <EyeOff v-if="showPassword" :size="15" />
                <Eye v-else :size="15" />
              </button>
            </div>
          </div>

          <button
            type="submit"
            :disabled="loading"
            class="w-full h-10 inline-flex items-center justify-center gap-2 bg-[#164B35] hover:bg-[#113C2A] disabled:opacity-50 text-white text-sm font-semibold rounded-lg transition-colors shadow-sm">
            <span>{{ loading ? 'Signing in...' : 'Sign in' }}</span>
            <ArrowRight v-if="!loading" :size="15" />
          </button>
        </form>

        <div class="flex items-center my-4">
          <div class="flex-1 h-px bg-[#18221D]/20"></div>
          <span class="px-3 text-[#2A3631] text-xs font-medium">or</span>
          <div class="flex-1 h-px bg-[#18221D]/20"></div>
        </div>

        <a
          :href="googleLoginUrl"
          class="flex items-center justify-center gap-2.5 w-full h-10 border border-white/70 bg-white/70 hover:bg-white/90 text-[#18221D] text-sm font-medium rounded-lg transition-colors">
          <svg width="15" height="15" viewBox="0 0 24 24" aria-hidden="true">
            <path fill="#4285F4" d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z"/>
            <path fill="#34A853" d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z"/>
            <path fill="#FBBC05" d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l2.85-2.22.81-.62z"/>
            <path fill="#EA4335" d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z"/>
          </svg>
          <span>Continue with Google</span>
        </a>

        <!-- Quick demo account selectors -->
        <div class="mt-5 pt-4 border-t border-[#18221D]/15">
          <div class="text-[11px] font-semibold text-[#2A3631] mb-2">Demo credentials</div>
          <div class="grid grid-cols-4 gap-1.5">
            <button
              type="button"
              @click="fillDemo('admin', 'admin123')"
              class="h-8 rounded-md border border-white/65 bg-white/65 hover:bg-white text-[11px] text-[#18221D] font-mono-tabular font-medium transition-colors">
              admin
            </button>
            <button
              type="button"
              @click="fillDemo('worker1', 'worker123')"
              class="h-8 rounded-md border border-white/65 bg-white/65 hover:bg-white text-[11px] text-[#18221D] font-mono-tabular font-medium transition-colors">
              worker1
            </button>
            <button
              type="button"
              @click="fillDemo('user1', 'user123')"
              class="h-8 rounded-md border border-white/65 bg-white/65 hover:bg-white text-[11px] text-[#18221D] font-mono-tabular font-medium transition-colors">
              user1
            </button>
            <button
              type="button"
              @click="fillDemo('canteen1', 'canteen123')"
              class="h-8 rounded-md border border-white/65 bg-white/65 hover:bg-white text-[11px] text-[#18221D] font-mono-tabular font-medium transition-colors">
              canteen
            </button>
          </div>
        </div>
      </div>
    </main>

    <!-- Minimal footer -->
    <footer class="relative z-10 px-6 sm:px-10 py-3.5 flex flex-wrap items-center justify-between gap-2 text-xs text-white/85 drop-shadow-[0_1px_4px_rgba(0,0,0,0.6)]">
      <span>Vidhana Soudha · Bengaluru</span>
      <span class="font-mono-tabular">12.9716° N, 77.5946° E</span>
    </footer>
  </div>
</template>
