<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { AlertCircle, ArrowRight, Eye, EyeOff } from 'lucide-vue-next'
import { fetchUser } from '../composables/useUser.js'
import { API_BASE } from '../config.js'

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
  <div class="min-h-screen bg-canvas grid grid-cols-1 lg:grid-cols-12">
    <!-- Left editorial civic panel -->
    <aside class="hidden lg:flex lg:col-span-7 relative bg-surface-deep border-r border-hairline overflow-hidden flex-col justify-between p-12">
      <!-- Subtle architectural civic grid + route SVG -->
      <svg
        class="absolute inset-0 w-full h-full pointer-events-none opacity-90"
        viewBox="0 0 800 900"
        preserveAspectRatio="xMidYMid slice"
        fill="none"
        aria-hidden="true">
        <defs>
          <pattern id="civic-grid" width="48" height="48" patternUnits="userSpaceOnUse">
            <path d="M 48 0 L 0 0 0 48" stroke="rgba(236,240,238,0.035)" stroke-width="1" />
          </pattern>
          <radialGradient id="vignette" cx="50%" cy="55%" r="65%">
            <stop offset="0%" stop-color="#0c0f0e" stop-opacity="0" />
            <stop offset="100%" stop-color="#0c0f0e" stop-opacity="0.92" />
          </radialGradient>
        </defs>

        <rect width="800" height="900" fill="url(#civic-grid)" />

        <!-- Subtle contour arcs representing municipal zones -->
        <circle cx="440" cy="490" r="140" stroke="rgba(236,240,238,0.06)" stroke-dasharray="3 6" />
        <circle cx="440" cy="490" r="240" stroke="rgba(236,240,238,0.04)" />
        <circle cx="440" cy="490" r="340" stroke="rgba(236,240,238,0.03)" stroke-dasharray="2 8" />

        <!-- Active collection route polylines -->
        <path
          class="route-path"
          d="M 120 620 L 210 560 L 310 590 L 420 485 L 540 440 L 660 360"
          stroke="#34d399"
          stroke-width="2"
          stroke-linecap="round"
          stroke-linejoin="round"
          stroke-opacity="0.85" />
        <path
          class="route-path-secondary"
          d="M 220 300 L 330 350 L 420 485 L 490 610 L 630 660"
          stroke="#60a5fa"
          stroke-width="1.5"
          stroke-linecap="round"
          stroke-linejoin="round"
          stroke-opacity="0.55" />
        <path
          d="M 160 760 L 310 590 L 450 530 L 610 510 L 730 430"
          stroke="rgba(236,240,238,0.12)"
          stroke-width="1"
          stroke-dasharray="4 6" />

        <!-- Route stops -->
        <circle cx="210" cy="560" r="4" fill="#171b19" stroke="#34d399" stroke-width="1.5" />
        <circle cx="310" cy="590" r="4" fill="#171b19" stroke="#34d399" stroke-width="1.5" />
        <circle cx="420" cy="485" r="7" fill="#34d399" fill-opacity="0.2" />
        <circle cx="420" cy="485" r="3.5" fill="#34d399" />
        <circle cx="540" cy="440" r="4" fill="#171b19" stroke="#34d399" stroke-width="1.5" />
        <circle cx="660" cy="360" r="5" fill="#edf1ee" />

        <circle cx="330" cy="350" r="3.5" fill="#171b19" stroke="#60a5fa" stroke-width="1.5" />
        <circle cx="490" cy="610" r="3.5" fill="#171b19" stroke="#60a5fa" stroke-width="1.5" />

        <circle cx="270" cy="445" r="3.5" fill="#e5a93c" />
        <circle cx="595" cy="510" r="3.5" fill="#e5a93c" />

        <!-- Monospace sector callouts -->
        <text x="434" y="476" fill="rgba(237,241,238,0.55)" font-family="IBM Plex Mono, monospace" font-size="11">HQ · 12.9716, 77.5946</text>
        <text x="552" y="432" fill="rgba(52,211,153,0.75)" font-family="IBM Plex Mono, monospace" font-size="11">Crew 01 · En route</text>
        <text x="200" y="286" fill="rgba(96,165,250,0.65)" font-family="IBM Plex Mono, monospace" font-size="11">Sector North · Cleared</text>
        <text x="282" y="449" fill="rgba(229,169,60,0.75)" font-family="IBM Plex Mono, monospace" font-size="11">Bin #104 · 98%</text>

        <rect width="800" height="900" fill="url(#vignette)" />
      </svg>

      <!-- Top brand mark -->
      <div class="relative z-10 flex items-center gap-2.5 animate-enter">
        <svg width="22" height="22" viewBox="0 0 24 24" fill="none" aria-hidden="true">
          <rect x="2" y="2" width="8" height="8" rx="2" fill="#34d399" />
          <rect x="14" y="2" width="8" height="8" rx="2" fill="#34d399" fill-opacity="0.35" />
          <rect x="2" y="14" width="8" height="8" rx="2" fill="#34d399" fill-opacity="0.35" />
          <rect x="14" y="14" width="8" height="8" rx="2" fill="#34d399" />
        </svg>
        <span class="text-base font-medium tracking-tight text-ink">EcoGrid</span>
        <span class="text-xs text-ink-muted font-mono-tabular ml-2">Municipal dispatch</span>
      </div>

      <!-- Center editorial statement -->
      <div class="relative z-10 max-w-lg animate-enter-delay-1">
        <h1 class="font-display text-5xl leading-[1.06] tracking-tight text-ink font-normal">
          Civic waste dispatch, mapped in real time
        </h1>
        <p class="text-base text-ink-secondary leading-relaxed mt-5 max-w-md">
          Coordinate citizen reports, sanitation crew routes, and live GPS verification across city zones from one calm operations console.
        </p>
      </div>

      <!-- Bottom operational ledger -->
      <div class="relative z-10 grid grid-cols-3 gap-6 pt-8 border-t border-hairline max-w-lg animate-enter-delay-2">
        <div>
          <div class="text-xs text-ink-muted">Active sectors</div>
          <div class="text-xl font-medium text-ink font-mono-tabular mt-1">10 zones</div>
        </div>
        <div>
          <div class="text-xs text-ink-muted">Field crews</div>
          <div class="text-xl font-medium text-ink font-mono-tabular mt-1">3 online</div>
        </div>
        <div>
          <div class="text-xs text-ink-muted">Telemetry</div>
          <div class="flex items-center gap-2 text-xl font-medium text-sage font-mono-tabular mt-1">
            <span class="w-1.5 h-1.5 rounded-full bg-sage"></span>
            <span>30s GPS</span>
          </div>
        </div>
      </div>
    </aside>

    <!-- Right auth form -->
    <main class="lg:col-span-5 flex items-center justify-center p-6 sm:p-12">
      <div class="w-full max-w-sm animate-enter">
        <!-- Mobile brand -->
        <div class="flex lg:hidden items-center gap-2.5 mb-10">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" aria-hidden="true">
            <rect x="2" y="2" width="8" height="8" rx="2" fill="#34d399" />
            <rect x="14" y="2" width="8" height="8" rx="2" fill="#34d399" fill-opacity="0.35" />
            <rect x="2" y="14" width="8" height="8" rx="2" fill="#34d399" fill-opacity="0.35" />
            <rect x="14" y="14" width="8" height="8" rx="2" fill="#34d399" />
          </svg>
          <span class="text-base font-medium tracking-tight text-ink">EcoGrid</span>
        </div>

        <h2 class="text-2xl font-medium tracking-tight text-ink">Sign in</h2>
        <p class="text-sm text-ink-secondary mt-1.5">Enter your credentials to open the dispatch portal</p>

        <div
          v-if="error"
          class="mt-6 p-3 rounded-lg bg-danger-muted border border-danger/30 text-danger text-sm flex items-center gap-2">
          <AlertCircle :size="16" :stroke-width="1.5" class="shrink-0" />
          <span>{{ error }}</span>
        </div>

        <form @submit.prevent="login" class="mt-8 space-y-4">
          <div>
            <label for="username" class="text-xs text-ink-secondary mb-1.5 block">Username or email</label>
            <input
              id="username"
              v-model="username"
              type="text"
              autocomplete="username"
              placeholder="admin"
              class="w-full h-11 bg-surface border border-hairline text-ink text-sm rounded-lg px-3.5 focus:outline-none focus:border-sage placeholder-ink-muted transition-colors duration-150" />
          </div>

          <div>
            <label for="password" class="text-xs text-ink-secondary mb-1.5 block">Password</label>
            <div class="relative">
              <input
                id="password"
                v-model="password"
                :type="showPassword ? 'text' : 'password'"
                autocomplete="current-password"
                placeholder="Enter password"
                class="w-full h-11 bg-surface border border-hairline text-ink text-sm rounded-lg pl-3.5 pr-10 focus:outline-none focus:border-sage placeholder-ink-muted transition-colors duration-150" />
              <button
                type="button"
                @click="showPassword = !showPassword"
                class="absolute right-0 top-0 h-11 w-10 inline-flex items-center justify-center text-ink-muted hover:text-ink-secondary transition-colors duration-150"
                :aria-label="showPassword ? 'Hide password' : 'Show password'">
                <EyeOff v-if="showPassword" :size="16" :stroke-width="1.5" />
                <Eye v-else :size="16" :stroke-width="1.5" />
              </button>
            </div>
          </div>

          <button
            type="submit"
            :disabled="loading"
            class="w-full h-11 mt-2 inline-flex items-center justify-center gap-2 bg-ink hover:bg-white disabled:opacity-50 text-canvas text-sm font-medium rounded-lg transition-colors duration-150 active:scale-[0.99]">
            <span>{{ loading ? 'Signing in...' : 'Sign in' }}</span>
            <ArrowRight v-if="!loading" :size="16" :stroke-width="1.5" />
          </button>
        </form>

        <div class="flex items-center my-6">
          <div class="flex-1 h-px bg-hairline"></div>
          <span class="px-3 text-ink-muted text-xs">or</span>
          <div class="flex-1 h-px bg-hairline"></div>
        </div>

        <a
          :href="googleLoginUrl"
          class="flex items-center justify-center gap-2.5 w-full h-11 border border-hairline bg-surface hover:bg-surface-raised hover:border-hairline-strong text-ink text-sm rounded-lg transition-colors duration-150">
          <svg width="16" height="16" viewBox="0 0 24 24" aria-hidden="true">
            <path fill="#4285F4" d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z"/>
            <path fill="#34A853" d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z"/>
            <path fill="#FBBC05" d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l2.85-2.22.81-.62z"/>
            <path fill="#EA4335" d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z"/>
          </svg>
          <span>Continue with Google</span>
        </a>

        <!-- Quick demo account selectors for presentation -->
        <div class="mt-8 pt-6 border-t border-hairline">
          <div class="text-xs text-ink-muted mb-2.5">Demo accounts</div>
          <div class="grid grid-cols-3 gap-2">
            <button
              type="button"
              @click="fillDemo('admin', 'admin123')"
              class="h-8 rounded-md border border-hairline bg-surface hover:border-hairline-strong hover:text-ink text-xs text-ink-secondary font-mono-tabular transition-colors duration-150">
              admin
            </button>
            <button
              type="button"
              @click="fillDemo('worker1', 'worker123')"
              class="h-8 rounded-md border border-hairline bg-surface hover:border-hairline-strong hover:text-ink text-xs text-ink-secondary font-mono-tabular transition-colors duration-150">
              worker1
            </button>
            <button
              type="button"
              @click="fillDemo('user1', 'user123')"
              class="h-8 rounded-md border border-hairline bg-surface hover:border-hairline-strong hover:text-ink text-xs text-ink-secondary font-mono-tabular transition-colors duration-150">
              user1
            </button>
          </div>
        </div>

        <p class="text-sm text-ink-muted mt-6">
          No account yet?
          <RouterLink to="/register" class="text-ink hover:text-sage underline underline-offset-4 transition-colors duration-150 ml-1">
            Create account
          </RouterLink>
        </p>
      </div>
    </main>
  </div>
</template>

<style scoped>
.route-path {
  stroke-dasharray: 760;
  stroke-dashoffset: 760;
  animation: drawRoute 1.6s cubic-bezier(0.22, 1, 0.36, 1) 0.15s forwards;
}

.route-path-secondary {
  stroke-dasharray: 560;
  stroke-dashoffset: 560;
  animation: drawRoute 1.4s cubic-bezier(0.22, 1, 0.36, 1) 0.35s forwards;
}

@keyframes drawRoute {
  to {
    stroke-dashoffset: 0;
  }
}
</style>
