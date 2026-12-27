<script setup>
import { ref, onUnmounted } from 'vue'
import { Camera, CheckCircle2, AlertCircle, QrCode, X } from 'lucide-vue-next'
import NavBar from '../components/NavBar.vue'
import { API_BASE } from '../config.js'

const code       = ref('')
const loading    = ref(false)
const result     = ref(null)
const error      = ref('')
const scanning   = ref(false)
const videoEl    = ref(null)
let mediaStream  = null
let scanInterval = null

async function redeemCode() {
  if (!code.value.trim()) {
    error.value = 'Enter or scan a coupon code'
    return
  }
  error.value = ''
  result.value = null
  loading.value = true

  const res = await fetch(API_BASE + '/api/canteen/redeem', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ code: code.value.trim() }),
    credentials: 'include',
  })

  loading.value = false
  const data = await res.json()
  if (res.ok) {
    result.value = data
    code.value = ''
  } else {
    error.value = data.error || 'Could not verify code'
  }
}

async function startScanner() {
  error.value = ''
  if (!('BarcodeDetector' in window)) {
    error.value = 'Camera QR scanning is not supported in this browser. Type the code instead.'
    return
  }
  try {
    mediaStream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } })
    scanning.value = true
    await new Promise(r => setTimeout(r, 100))
    if (videoEl.value) {
      videoEl.value.srcObject = mediaStream
      await videoEl.value.play()
    }
    const detector = new window.BarcodeDetector({ formats: ['qr_code'] })
    scanInterval = setInterval(async () => {
      if (!videoEl.value) return
      try {
        const codes = await detector.detect(videoEl.value)
        if (codes.length > 0 && codes[0].rawValue) {
          code.value = codes[0].rawValue
          stopScanner()
          await redeemCode()
        }
      } catch {
        // Ignore transient frame decode errors
      }
    }, 400)
  } catch {
    error.value = 'Could not access the camera. Type the code instead.'
    stopScanner()
  }
}

function stopScanner() {
  scanning.value = false
  if (scanInterval) {
    clearInterval(scanInterval)
    scanInterval = null
  }
  if (mediaStream) {
    mediaStream.getTracks().forEach(t => t.stop())
    mediaStream = null
  }
}

onUnmounted(stopScanner)
</script>

<template>
  <div class="min-h-screen bg-canvas">
    <NavBar />

    <main class="max-w-lg mx-auto px-6 py-12">
      <div class="bg-surface border border-hairline rounded-2xl p-8 animate-enter">
        <div class="flex items-center gap-2.5 mb-2">
          <QrCode :size="20" :stroke-width="1.5" class="text-sage" />
          <h1 class="text-xl font-medium text-ink">Canteen redemption</h1>
        </div>
        <p class="text-sm text-ink-secondary mb-6">
          Scan a student's coupon QR code or type the code to verify and mark it used
        </p>

        <div v-if="error" class="mb-5 p-3 rounded-lg bg-danger-muted border border-danger/30 text-danger text-sm flex items-center gap-2">
          <AlertCircle :size="16" :stroke-width="1.5" class="shrink-0" />
          <span>{{ error }}</span>
        </div>

        <div v-if="result" class="mb-5 p-4 rounded-xl bg-sage-muted border border-sage/30 text-sage text-sm">
          <div class="flex items-center gap-2 font-medium">
            <CheckCircle2 :size="17" :stroke-width="1.5" />
            <span>{{ result.couponName }} — marked as used</span>
          </div>
          <div class="text-xs text-ink-secondary font-mono-tabular mt-1.5">
            Code: {{ result.code }} · {{ result.cost }} pts
          </div>
        </div>

        <div v-if="scanning" class="mb-5 rounded-xl overflow-hidden border border-hairline relative bg-black">
          <video ref="videoEl" class="w-full h-56 object-cover" playsinline muted></video>
          <button
            @click="stopScanner"
            class="absolute top-2 right-2 h-8 w-8 rounded-lg bg-surface/90 text-ink inline-flex items-center justify-center">
            <X :size="16" :stroke-width="1.5" />
          </button>
        </div>

        <form @submit.prevent="redeemCode" class="space-y-4">
          <div>
            <label for="coupon-code" class="text-xs text-ink-secondary mb-1.5 block">Coupon code</label>
            <input
              id="coupon-code"
              v-model="code"
              type="text"
              placeholder="ECO-XXXXXXXX"
              class="w-full h-11 bg-surface-deep border border-hairline text-ink text-sm font-mono-tabular uppercase rounded-lg px-3.5 focus:outline-none focus:border-sage placeholder-ink-muted" />
          </div>

          <div class="flex gap-2.5">
            <button
              type="submit"
              :disabled="loading"
              class="flex-1 h-11 bg-[#164B35] hover:bg-[#113C2A] disabled:opacity-50 text-white text-sm font-medium rounded-lg transition-colors">
              {{ loading ? 'Verifying...' : 'Verify & mark used' }}
            </button>
            <button
              type="button"
              @click="scanning ? stopScanner() : startScanner()"
              class="h-11 px-4 inline-flex items-center gap-2 border border-hairline bg-surface-raised hover:border-sage/50 text-ink text-sm rounded-lg transition-colors">
              <Camera :size="16" :stroke-width="1.5" />
              <span>{{ scanning ? 'Stop' : 'Scan' }}</span>
            </button>
          </div>
        </form>
      </div>
    </main>
  </div>
</template>
