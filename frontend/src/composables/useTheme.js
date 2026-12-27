import { ref, watchEffect } from 'vue'

const STORAGE_KEY = 'ecogrid-theme'
const initial = typeof window !== 'undefined'
  ? (localStorage.getItem(STORAGE_KEY) || 'light')
  : 'light'

export const theme = ref(initial === 'dark' ? 'dark' : 'light')

watchEffect(() => {
  if (typeof document !== 'undefined') {
    document.documentElement.setAttribute('data-theme', theme.value)
  }
  if (typeof localStorage !== 'undefined') {
    localStorage.setItem(STORAGE_KEY, theme.value)
  }
})

export function toggleTheme() {
  theme.value = theme.value === 'dark' ? 'light' : 'dark'
}

export function setTheme(next) {
  theme.value = next === 'dark' ? 'dark' : 'light'
}
