<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { LogOut } from 'lucide-vue-next'
import { user, clearUser } from '../composables/useUser.js'
import { API_BASE } from '../config.js'

const router = useRouter()

const roleLabel = computed(() => {
  if (user.role === 'ADMIN') return 'Operations admin'
  if (user.role === 'WORKER') return 'Field crew'
  if (user.role === 'CANTEEN') return 'Canteen staff'
  return 'Citizen'
})

async function logout() {
  await fetch(API_BASE + '/logout', { method: 'POST', credentials: 'include' })
  clearUser()
  router.push('/login')
}
</script>

<template>
  <header class="h-16 bg-surface border-b border-hairline">
    <div class="max-w-7xl mx-auto h-full px-6 flex items-center justify-between gap-4">
      <div class="flex items-center gap-4">
        <div class="flex items-center gap-2.5">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" aria-hidden="true">
            <rect x="2" y="2" width="8" height="8" rx="2" fill="#34d399" />
            <rect x="14" y="2" width="8" height="8" rx="2" fill="#34d399" fill-opacity="0.35" />
            <rect x="2" y="14" width="8" height="8" rx="2" fill="#34d399" fill-opacity="0.35" />
            <rect x="14" y="14" width="8" height="8" rx="2" fill="#34d399" />
          </svg>
          <span class="text-base font-medium tracking-tight text-ink">EcoGrid</span>
        </div>

        <span class="h-4 w-px bg-hairline-strong hidden sm:block"></span>

        <div class="hidden sm:flex items-center gap-2 text-xs text-ink-secondary">
          <span class="w-1.5 h-1.5 rounded-full bg-sage"></span>
          <span>{{ roleLabel }}</span>
        </div>
      </div>

      <div class="flex items-center gap-4">
        <RouterLink
          v-if="user.role === 'USER'"
          to="/rewards"
          class="text-sm text-ink-secondary hover:text-sage transition-colors duration-150">
          Green Points
        </RouterLink>
        <RouterLink
          v-if="user.role === 'USER'"
          to="/"
          class="text-sm text-ink-secondary hover:text-ink transition-colors duration-150 hidden sm:block">
          Reports
        </RouterLink>
        <span class="text-sm text-ink-secondary font-mono-tabular hidden sm:block">{{ user.email }}</span>
        <button
          @click="logout"
          class="inline-flex items-center gap-2 h-9 px-3.5 rounded-lg border border-hairline bg-surface-raised/60 text-sm text-ink-secondary hover:text-ink hover:border-hairline-strong transition-colors duration-150 active:scale-[0.99]">
          <LogOut :size="16" :stroke-width="1.5" />
          <span>Sign out</span>
        </button>
      </div>
    </div>
  </header>
</template>
