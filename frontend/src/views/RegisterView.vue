<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { AlertCircle, CheckCircle2, Shield, Truck, User } from 'lucide-vue-next'
import { API_BASE } from '../config.js'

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
  <div class="min-h-screen bg-canvas flex items-center justify-center p-6">
    <div class="w-full max-w-md bg-surface rounded-2xl p-8 border border-hairline animate-enter">
      <!-- Brand -->
      <div class="flex items-center gap-2.5 mb-8">
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" aria-hidden="true">
          <rect x="2" y="2" width="8" height="8" rx="2" fill="#34d399" />
          <rect x="14" y="2" width="8" height="8" rx="2" fill="#34d399" fill-opacity="0.35" />
          <rect x="2" y="14" width="8" height="8" rx="2" fill="#34d399" fill-opacity="0.35" />
          <rect x="14" y="14" width="8" height="8" rx="2" fill="#34d399" />
        </svg>
        <span class="text-base font-medium tracking-tight text-ink">EcoGrid</span>
      </div>

      <h1 class="text-2xl font-medium tracking-tight text-ink">Create account</h1>
      <p class="text-sm text-ink-secondary mt-1.5 mb-6">Join the municipal waste dispatch network</p>

      <div
        v-if="success"
        class="mb-5 p-3 rounded-lg bg-sage-muted border border-sage/30 text-sage text-sm flex items-center gap-2">
        <CheckCircle2 :size="16" :stroke-width="1.5" class="shrink-0" />
        <span>{{ success }}</span>
      </div>

      <div
        v-if="error"
        class="mb-5 p-3 rounded-lg bg-danger-muted border border-danger/30 text-danger text-sm flex items-center gap-2">
        <AlertCircle :size="16" :stroke-width="1.5" class="shrink-0" />
        <span>{{ error }}</span>
      </div>

      <form @submit.prevent="register" class="space-y-4">
        <div>
          <label for="reg-username" class="text-xs text-ink-secondary mb-1.5 block">Username</label>
          <input
            id="reg-username"
            v-model="username"
            type="text"
            placeholder="Choose a username"
            class="w-full h-11 bg-surface-deep border border-hairline text-ink text-sm rounded-lg px-3.5 focus:outline-none focus:border-sage placeholder-ink-muted transition-colors duration-150" />
        </div>

        <div>
          <label for="reg-password" class="text-xs text-ink-secondary mb-1.5 block">Password</label>
          <input
            id="reg-password"
            v-model="password"
            type="password"
            placeholder="Create a password"
            class="w-full h-11 bg-surface-deep border border-hairline text-ink text-sm rounded-lg px-3.5 focus:outline-none focus:border-sage placeholder-ink-muted transition-colors duration-150" />
        </div>

        <div>
          <span class="text-xs text-ink-secondary mb-1.5 block">Role</span>
          <div class="grid grid-cols-3 gap-2">
            <button
              v-for="r in roleOptions"
              :key="r.value"
              type="button"
              @click="role = r.value"
              :class="role === r.value
                ? 'bg-surface-raised text-ink border-sage/60'
                : 'bg-surface-deep text-ink-muted border-hairline hover:border-hairline-strong hover:text-ink-secondary'"
              class="h-10 inline-flex items-center justify-center gap-1.5 rounded-lg border text-xs font-medium transition-colors duration-150">
              <component :is="r.icon" :size="14" :stroke-width="1.5" />
              <span>{{ r.label }}</span>
            </button>
          </div>
        </div>

        <button
          type="submit"
          :disabled="loading"
          class="w-full h-11 mt-2 bg-ink hover:bg-white disabled:opacity-50 text-canvas text-sm font-medium rounded-lg transition-colors duration-150 active:scale-[0.99]">
          {{ loading ? 'Creating account...' : 'Create account' }}
        </button>
      </form>

      <p class="text-sm text-ink-muted mt-6">
        Already registered?
        <RouterLink to="/login" class="text-ink hover:text-sage underline underline-offset-4 transition-colors duration-150 ml-1">
          Sign in
        </RouterLink>
      </p>
    </div>
  </div>
</template>
