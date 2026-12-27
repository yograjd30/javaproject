<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { LogOut, Moon, Sun } from 'lucide-vue-next'
import { user, clearUser } from '../composables/useUser.js'
import { theme, toggleTheme } from '../composables/useTheme.js'
import { API_BASE } from '../config.js'

const router = useRouter()

const roleLabel = computed(() => {
  if (user.role === 'ADMIN') return 'Operations'
  if (user.role === 'WORKER') return 'Field Crew'
  if (user.role === 'CANTEEN') return 'Canteen'
  return 'Citizen'
})

async function logout() {
  await fetch(API_BASE + '/logout', { method: 'POST', credentials: 'include' })
  clearUser()
  router.push('/login')
}
</script>

<template>
  <header class="h-14 bg-surface border-b border-hairline sticky top-0 z-30">
    <div class="max-w-[1600px] mx-auto h-full px-5 sm:px-6 flex items-center justify-between gap-4">
      <div class="flex items-center gap-3">
        <div class="flex items-center gap-2">
          <div class="w-6 h-6 rounded bg-[#164B35] flex items-center justify-center shrink-0">
            <svg width="13" height="13" viewBox="0 0 24 24" fill="none" aria-hidden="true">
              <rect x="3" y="3" width="7.5" height="7.5" rx="1" fill="#F7F6F2" />
              <rect x="13.5" y="3" width="7.5" height="7.5" rx="1" fill="#F7F6F2" fill-opacity="0.45" />
              <rect x="3" y="13.5" width="7.5" height="7.5" rx="1" fill="#F7F6F2" fill-opacity="0.45" />
              <rect x="13.5" y="13.5" width="7.5" height="7.5" rx="1" fill="#F7F6F2" />
            </svg>
          </div>
          <span class="font-display text-[15px] font-semibold tracking-tight text-ink">EcoGrid</span>
        </div>

        <span class="h-3.5 w-px bg-hairline-strong hidden sm:block"></span>

        <span class="hidden sm:inline text-xs font-medium text-ink-muted">
          {{ roleLabel }}
        </span>
      </div>

      <div class="flex items-center gap-2.5">
        <RouterLink
          v-if="user.role === 'USER'"
          to="/rewards"
          class="text-xs font-medium text-ink-secondary hover:text-ink transition-colors px-2">
          Green Points
        </RouterLink>

        <RouterLink
          v-if="user.role === 'USER'"
          to="/"
          class="text-xs font-medium text-ink-secondary hover:text-ink transition-colors hidden sm:block px-2">
          Reports
        </RouterLink>

        <span class="text-xs text-ink-muted font-mono-tabular hidden md:block px-1.5">{{ user.email }}</span>

        <button
          @click="toggleTheme"
          :title="theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'"
          class="h-8 w-8 rounded-md border border-hairline bg-surface hover:bg-surface-raised text-ink-secondary hover:text-ink inline-flex items-center justify-center transition-colors">
          <Sun v-if="theme === 'dark'" :size="14" :stroke-width="1.6" />
          <Moon v-else :size="14" :stroke-width="1.6" />
        </button>

        <button
          @click="logout"
          class="inline-flex items-center gap-1.5 h-8 px-2.5 rounded-md border border-hairline bg-surface hover:bg-surface-raised text-xs font-medium text-ink-secondary hover:text-ink transition-colors">
          <LogOut :size="13" :stroke-width="1.6" />
          <span class="hidden sm:inline">Sign out</span>
        </button>
      </div>
    </div>
  </header>
</template>
