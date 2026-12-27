<script setup>
import { ref, computed, onMounted, onUnmounted, watch, nextTick } from 'vue'
import { Play, Square, RotateCcw, Sparkles, X, Navigation, AlertTriangle, Video, CheckCircle2, Maximize2, Minimize2 } from 'lucide-vue-next'

const props = defineProps({
  bins:            { type: Array, default: () => [] },
  complaints:      { type: Array, default: () => [] },
  workers:         { type: Array, default: () => [] },
  workerLocations: { type: Array, default: () => [] },
})

const emit = defineEmits(['assign-worker'])

const rootRef           = ref(null)
const containerRef      = ref(null)
const isFullscreen      = ref(false)
const webglSupported    = ref(true)
const selectedBin       = ref(null)
const selectedWorker    = ref('')
const touring           = ref(false)
const demoRunning       = ref(false)
const followCam         = ref(false)
const timeOfDay         = ref('AFTERNOON') // MORNING | AFTERNOON | EVENING
const cityTheme         = ref('LIGHT')     // LIGHT | DARK
const weather           = ref('CLEAR')     // CLEAR | RAIN | SNOW
const simOverrides      = ref({})
const cleanedCount      = ref(0)
const pointsAwarded     = ref(0)
const verificationCard  = ref(null) // { binName, before, after, worker }
const statusText        = ref('Virtual city online · Drag to orbit, scroll to zoom')
const projectedBinTags  = ref([])
const projectedCrewTags = ref([])

let THREE            = null
let OrbitControls    = null
let renderer         = null
let scene            = null
let camera           = null
let controls         = null
let hemiLight        = null
let sunLight         = null
let rafId            = null
let raycaster        = null
let pointer          = null
let reducedMotion    = false
let demoCancelled    = false
let tourTimer        = null
let tourIdx          = 0
let cameraTargetPos  = null
let cameraTargetLook = null
let activeTruckRef   = null

const binMeshes       = new Map() // binId -> { group, fillBar, halo, hitMesh, pos }
const crewTrucks      = []        // [{ group, beacon, headlights, username, home }]
const streetLampBulbs = []        // MeshBasicMaterial refs
const buildingWallMats = []       // { mat, dayTex, nightTex }
const pondRipples     = []        // Mesh refs
let activeRouteLine   = null
let activeWorkRing    = null
// Weather & environment material refs
let groundMatRef      = null
let basePlinthMatRef  = null
let roadMatRef        = null
let parkMatRef        = null
let pondMatRef        = null
let roofMatRef        = null
let padMatRef         = null
let gardenMatRef      = null
let treeLeafMatRefs   = []
let rainLines         = null
let snowPoints        = null
let rainPositions     = null
let snowPositions     = null
const RAIN_COUNT      = 1600
const SNOW_COUNT      = 1400

const ROAD_OFFSETS = [-24, -12, 0, 12, 24]

// Placed right on road intersections so trucks can drive to them cleanly
const BIN_SLOTS = [
  { x: -12, z: -12 },
  { x:  12, z: -12 },
  { x: -12, z:  12 },
  { x:  12, z:  12 },
  { x:   0, z: -24 },
  { x: -24, z:   0 },
]

const TIME_PRESETS = {
  MORNING: {
    sky: 0xd9e8f5, fog: 0xd9e8f5, hemiSky: 0xf4f9ff, hemiGround: 0x8f99a3, hemiInt: 0.9,
    sunColor: 0xffe9c7, sunInt: 1.05, sunPos: [-32, 34, 24], lampsOn: false,
  },
  AFTERNOON: {
    sky: 0xdbe5ef, fog: 0xdbe5ef, hemiSky: 0xf8fbff, hemiGround: 0x8f99a3, hemiInt: 0.95,
    sunColor: 0xfff8eb, sunInt: 1.2, sunPos: [28, 44, 22], lampsOn: false,
  },
  EVENING: {
    sky: 0x162133, fog: 0x162133, hemiSky: 0x4b6285, hemiGround: 0x1b2430, hemiInt: 0.62,
    sunColor: 0xf2a65a, sunInt: 0.55, sunPos: [38, 16, -26], lampsOn: true,
  },
}

const mappedBins = computed(() => {
  return props.bins.slice(0, BIN_SLOTS.length).map((b, i) => {
    const hasOv = Object.prototype.hasOwnProperty.call(simOverrides.value, b.binId)
    const fill = hasOv ? simOverrides.value[b.binId] : Number(b.currentFill || 0)
    return {
      ...b,
      slot: BIN_SLOTS[i],
      shortName: (b.binName || b.binId).split(' ').slice(0, 2).join(' '),
      displayFill: Math.max(0, Math.min(100, Math.round(fill * 10) / 10)),
    }
  })
})

function hasWebGL() {
  try {
    const c = document.createElement('canvas')
    return !!(window.WebGLRenderingContext && (c.getContext('webgl2') || c.getContext('webgl')))
  } catch {
    return false
  }
}

function statusHex(fill) {
  if (fill > 80) return 0xc94040
  if (fill >= 50) return 0xd49027
  return 0x2e9e68
}

function statusCss(fill) {
  if (fill > 80) return '#c94040'
  if (fill >= 50) return '#d49027'
  return '#2e9e68'
}

// Snap a coordinate to the nearest road axis line
function nearestRoad(v) {
  let best = ROAD_OFFSETS[0]
  let minD = Infinity
  for (const r of ROAD_OFFSETS) {
    const d = Math.abs(v - r)
    if (d < minD) { minD = d; best = r }
  }
  return best
}

// Compute a clean 90° road-following Manhattan path along the city grid
function computeRoadPath(from, to) {
  const fx = nearestRoad(from.x)
  const fz = nearestRoad(from.z)
  const tx = nearestRoad(to.x)
  const tz = nearestRoad(to.z)
  const pts = [{ x: from.x, z: from.z }]
  if (Math.abs(from.x - fx) > 0.1 || Math.abs(from.z - fz) > 0.1) {
    pts.push({ x: fx, z: fz })
  }
  if (fx !== tx && fz !== tz) {
    // Turn cleanly at an intersection
    pts.push({ x: tx, z: fz })
  }
  pts.push({ x: tx, z: tz })
  return pts
}

function createWindowTexture(baseColor, windowColor, isNight = false, isGlass = false) {
  const canvas = document.createElement('canvas')
  canvas.width = 256
  canvas.height = 512
  const ctx = canvas.getContext('2d')
  ctx.fillStyle = baseColor
  ctx.fillRect(0, 0, 256, 512)

  // Subtle architectural spandrel bands & vertical concrete grain
  ctx.fillStyle = 'rgba(0,0,0,0.045)'
  for (let y = 0; y < 512; y += 32) {
    ctx.fillRect(0, y, 256, 3)
  }

  if (isGlass) {
    // Curtain-wall glass tower: continuous horizontal glazing bands + crisp mullions
    for (let y = 6; y < 504; y += 32) {
      const grad = ctx.createLinearGradient(0, y, 0, y + 22)
      if (isNight) {
        grad.addColorStop(0, '#2a3c52')
        grad.addColorStop(1, '#1e2c3d')
      } else {
        grad.addColorStop(0, '#8ba6bd')
        grad.addColorStop(1, windowColor)
      }
      ctx.fillStyle = grad
      ctx.fillRect(4, y, 248, 22)

      // Occasional warm lit interior bays at night
      if (isNight) {
        for (let x = 8; x < 248; x += 28) {
          if ((x * 7 + y * 13) % 5 === 0) {
            ctx.fillStyle = 'rgba(252, 217, 141, 0.78)'
            ctx.fillRect(x, y + 2, 20, 18)
          }
        }
      }
      // Subtle vertical mullions
      ctx.fillStyle = isNight ? 'rgba(15,23,36,0.6)' : 'rgba(240,244,248,0.45)'
      for (let x = 0; x < 256; x += 28) {
        ctx.fillRect(x, y, 2, 22)
      }
    }
  } else {
    // Framed architectural windows with sills & soft curtains/highlights
    for (let y = 10; y < 500; y += 32) {
      for (let x = 14; x < 240; x += 34) {
        // Window frame shadow
        ctx.fillStyle = 'rgba(0,0,0,0.22)'
        ctx.fillRect(x - 1, y - 1, 20, 17)

        const litSeed = (x * 13 + y * 29) % 7
        if (isNight) {
          ctx.fillStyle = litSeed < 2 ? '#fcd98d' : litSeed === 3 ? '#cfe1f5' : '#263242'
        } else {
          ctx.fillStyle = litSeed === 0 ? '#a9bed1' : windowColor
        }
        ctx.fillRect(x, y, 18, 15)

        // Subtle window mullion cross & sill
        ctx.fillStyle = 'rgba(255,255,255,0.25)'
        ctx.fillRect(x + 8, y, 1.5, 15)
        ctx.fillStyle = 'rgba(240,240,240,0.55)'
        ctx.fillRect(x - 2, y + 15, 22, 2.5)
      }
    }
  }

  const tex = new THREE.CanvasTexture(canvas)
  tex.wrapS = THREE.RepeatWrapping
  tex.wrapT = THREE.RepeatWrapping
  return tex
}

function applyEnvironmentState() {
  if (!scene || !hemiLight || !sunLight) return
  const isDark = cityTheme.value === 'DARK' || timeOfDay.value === 'EVENING'
  const w = weather.value

  // Base lighting preset from timeOfDay / dark mode
  let p = isDark
    ? { ...TIME_PRESETS.EVENING }
    : timeOfDay.value === 'MORNING'
      ? { ...TIME_PRESETS.MORNING }
      : { ...TIME_PRESETS.AFTERNOON }

  // Adjust sky, fog & sun realistically for Rain or Winter Snow
  if (w === 'RAIN') {
    p.sky = isDark ? 0x101826 : 0x9aa8b8
    p.fog = isDark ? 0x101826 : 0x9aa8b8
    p.sunInt = isDark ? 0.3 : 0.45
    p.hemiInt = isDark ? 0.55 : 0.78
    p.lampsOn = true
  } else if (w === 'SNOW') {
    p.sky = isDark ? 0x1a2638 : 0xdde6ef
    p.fog = isDark ? 0x1a2638 : 0xdde6ef
    p.sunInt = isDark ? 0.5 : 0.92
    p.hemiInt = isDark ? 0.72 : 1.12
    p.lampsOn = isDark
  }

  scene.background.setHex(p.sky)
  scene.fog.color.setHex(p.fog)
  scene.fog.near = w === 'RAIN' ? 45 : w === 'SNOW' ? 50 : 75
  scene.fog.far = w === 'RAIN' ? 115 : w === 'SNOW' ? 125 : 165
  hemiLight.color.setHex(p.hemiSky)
  hemiLight.groundColor.setHex(p.hemiGround)
  hemiLight.intensity = p.hemiInt
  sunLight.color.setHex(p.sunColor)
  sunLight.intensity = p.sunInt
  sunLight.position.set(p.sunPos[0], p.sunPos[1], p.sunPos[2])

  // Realistic surface updates for seasons + dark/light mode
  if (groundMatRef) {
    groundMatRef.color.setHex(w === 'SNOW' ? (isDark ? 0xb4c2cf : 0xeaf0f5) : isDark ? 0x222c38 : 0xd9e0e3)
  }
  if (basePlinthMatRef) {
    basePlinthMatRef.color.setHex(w === 'SNOW' ? (isDark ? 0x7c8a99 : 0xcbd5df) : isDark ? 0x1b222c : 0xbec6ce)
  }
  if (padMatRef) {
    padMatRef.color.setHex(w === 'SNOW' ? (isDark ? 0x9aa9b8 : 0xeef2f6) : isDark ? 0x2a333f : 0xe4e7ea)
  }
  if (roadMatRef) {
    if (w === 'RAIN') {
      roadMatRef.color.setHex(isDark ? 0x1c222a : 0x2b323b)
      roadMatRef.roughness = 0.22
      roadMatRef.metalness = 0.32
    } else if (w === 'SNOW') {
      roadMatRef.color.setHex(isDark ? 0x34404d : 0x5c6670)
      roadMatRef.roughness = 0.78
      roadMatRef.metalness = 0.05
    } else {
      roadMatRef.color.setHex(isDark ? 0x242a33 : 0x353c45)
      roadMatRef.roughness = 0.9
      roadMatRef.metalness = 0.0
    }
  }
  if (roofMatRef) {
    roofMatRef.color.setHex(w === 'SNOW' ? (isDark ? 0x9fb0c2 : 0xf0f4f8) : isDark ? 0x454e59 : 0x8f9aa5)
  }
  if (parkMatRef) {
    parkMatRef.color.setHex(w === 'SNOW' ? (isDark ? 0x9cb0c2 : 0xe5edf3) : isDark ? 0x2c4730 : 0x76a273)
  }
  if (gardenMatRef) {
    gardenMatRef.color.setHex(w === 'SNOW' ? (isDark ? 0xa5b7c7 : 0xe7eff5) : isDark ? 0x2b422d : 0x5f8c58)
  }
  if (pondMatRef) {
    pondMatRef.color.setHex(w === 'SNOW' ? (isDark ? 0x5c7c94 : 0xaacde0) : isDark ? 0x2a516e : 0x629ec0)
    pondMatRef.roughness = w === 'SNOW' ? 0.42 : 0.16
  }
  treeLeafMatRefs.forEach((m, i) => {
    if (w === 'SNOW') m.color.setHex(i === 0 ? 0x9db4c4 : 0xb2c5d4)
    else if (isDark) m.color.setHex(i === 0 ? 0x2a452d : 0x335235)
    else m.color.setHex(i === 0 ? 0x4f7f52 : 0x619160)
  })

  for (const mat of streetLampBulbs) {
    mat.color.setHex(p.lampsOn ? 0xffdf9a : 0xdbe3ea)
  }
  for (const entry of buildingWallMats) {
    entry.mat.map = p.lampsOn ? entry.nightTex : entry.dayTex
    entry.mat.emissive.setHex(p.lampsOn ? 0x1e293b : 0x000000)
    entry.mat.needsUpdate = true
  }
  for (const truck of crewTrucks) {
    truck.headlights.forEach(h => {
      h.material.color.setHex(p.lampsOn ? 0xfff0b3 : 0xdbeafe)
    })
  }

  // Toggle particle visibility
  if (rainLines) rainLines.visible = (w === 'RAIN')
  if (snowPoints) snowPoints.visible = (w === 'SNOW')
}

function setCityTheme(mode) {
  cityTheme.value = mode
  if (mode === 'DARK') timeOfDay.value = 'EVENING'
  else if (timeOfDay.value === 'EVENING') timeOfDay.value = 'AFTERNOON'
}

function buildWeatherSystems() {
  // 1. Slanted realistic rain streaks (LineSegments)
  const rGeo = new THREE.BufferGeometry()
  rainPositions = new Float32Array(RAIN_COUNT * 2 * 3)
  for (let i = 0; i < RAIN_COUNT; i++) {
    const x = (Math.random() - 0.5) * 90
    const y = Math.random() * 44
    const z = (Math.random() - 0.5) * 90
    const idx = i * 6
    rainPositions[idx] = x
    rainPositions[idx + 1] = y
    rainPositions[idx + 2] = z
    rainPositions[idx + 3] = x + 0.18
    rainPositions[idx + 4] = y - 1.35
    rainPositions[idx + 5] = z + 0.08
  }
  rGeo.setAttribute('position', new THREE.BufferAttribute(rainPositions, 3))
  const rMat = new THREE.LineBasicMaterial({
    color: 0xd0e4f7,
    transparent: true,
    opacity: 0.55,
  })
  rainLines = new THREE.LineSegments(rGeo, rMat)
  rainLines.visible = false
  scene.add(rainLines)

  // 2. Soft drifting snowflakes (Points with circular radial canvas sprite)
  const sCanvas = document.createElement('canvas')
  sCanvas.width = 32
  sCanvas.height = 32
  const sCtx = sCanvas.getContext('2d')
  const grad = sCtx.createRadialGradient(16, 16, 0, 16, 16, 16)
  grad.addColorStop(0, 'rgba(255,255,255,0.95)')
  grad.addColorStop(0.5, 'rgba(240,248,255,0.65)')
  grad.addColorStop(1, 'rgba(255,255,255,0)')
  sCtx.fillStyle = grad
  sCtx.fillRect(0, 0, 32, 32)
  const sTex = new THREE.CanvasTexture(sCanvas)

  const sGeo = new THREE.BufferGeometry()
  snowPositions = new Float32Array(SNOW_COUNT * 3)
  for (let i = 0; i < SNOW_COUNT; i++) {
    snowPositions[i * 3] = (Math.random() - 0.5) * 90
    snowPositions[i * 3 + 1] = Math.random() * 40
    snowPositions[i * 3 + 2] = (Math.random() - 0.5) * 90
  }
  sGeo.setAttribute('position', new THREE.BufferAttribute(snowPositions, 3))
  const sMat = new THREE.PointsMaterial({
    size: 0.55,
    map: sTex,
    transparent: true,
    opacity: 0.9,
    depthWrite: false,
  })
  snowPoints = new THREE.Points(sGeo, sMat)
  snowPoints.visible = false
  scene.add(snowPoints)
}

function buildCityEnvironment() {
  // Architectural plinth (expanded to fit outer building ring)
  basePlinthMatRef = new THREE.MeshStandardMaterial({ color: 0xbec6ce, roughness: 0.95 })
  const base = new THREE.Mesh(
    new THREE.BoxGeometry(92, 2, 92),
    basePlinthMatRef
  )
  base.position.y = -1.02
  base.receiveShadow = true
  scene.add(base)

  // Ground lawn/plaza
  groundMatRef = new THREE.MeshStandardMaterial({ color: 0xd9e0e3, roughness: 0.92 })
  const ground = new THREE.Mesh(
    new THREE.PlaneGeometry(90, 90),
    groundMatRef
  )
  ground.rotation.x = -Math.PI / 2
  ground.receiveShadow = true
  scene.add(ground)

  // Wide 2-lane roads + center dashed divider + crisp outer edge lines
  const roadMat = new THREE.MeshStandardMaterial({ color: 0x353c45, roughness: 0.9 })
  roadMatRef = roadMat
  const stripeMat = new THREE.MeshBasicMaterial({ color: 0xe8edf2 })
  const edgeMat = new THREE.MeshBasicMaterial({ color: 0x9aa5b1 })
  const ROAD_WIDTH = 7.2
  for (const offset of ROAD_OFFSETS) {
    const hRoad = new THREE.Mesh(new THREE.BoxGeometry(72, 0.06, ROAD_WIDTH), roadMat)
    hRoad.position.set(0, 0.03, offset)
    hRoad.receiveShadow = true
    scene.add(hRoad)

    const vRoad = new THREE.Mesh(new THREE.BoxGeometry(ROAD_WIDTH, 0.06, 72), roadMat)
    vRoad.position.set(offset, 0.03, 0)
    vRoad.receiveShadow = true
    scene.add(vRoad)

    // Subtle outer lane edge lines
    for (const side of [-3.35, 3.35]) {
      const hEdge = new THREE.Mesh(new THREE.PlaneGeometry(72, 0.08), edgeMat)
      hEdge.rotation.x = -Math.PI / 2
      hEdge.position.set(0, 0.066, offset + side)
      scene.add(hEdge)

      const vEdge = new THREE.Mesh(new THREE.PlaneGeometry(0.08, 72), edgeMat)
      vEdge.rotation.x = -Math.PI / 2
      vEdge.position.set(offset + side, 0.066, 0)
      scene.add(vEdge)
    }

    for (let d = -32; d <= 32; d += 4.2) {
      if (ROAD_OFFSETS.some(r => Math.abs(d - r) < 4.2)) continue
      const hDash = new THREE.Mesh(new THREE.PlaneGeometry(1.9, 0.14), stripeMat)
      hDash.rotation.x = -Math.PI / 2
      hDash.position.set(d, 0.07, offset)
      scene.add(hDash)

      const vDash = new THREE.Mesh(new THREE.PlaneGeometry(0.14, 1.9), stripeMat)
      vDash.rotation.x = -Math.PI / 2
      vDash.position.set(offset, 0.07, d)
      scene.add(vDash)
    }
  }

  // Zebra crosswalks + Streetlights at inner intersections (widened for 2-lane roads)
  const poleMat = new THREE.MeshStandardMaterial({ color: 0x4b5563, roughness: 0.6, metalness: 0.35 })
  const lampOffsets = [[-4.0, -4.0], [4.0, 4.0]]
  for (const rx of [-12, 0, 12]) {
    for (const rz of [-12, 0, 12]) {
      for (const s of [-2.4, -1.2, 0, 1.2, 2.4]) {
        for (const side of [-4.25, 4.25]) {
          const b1 = new THREE.Mesh(new THREE.PlaneGeometry(1.0, 0.42), stripeMat)
          b1.rotation.x = -Math.PI / 2
          b1.position.set(rx + side, 0.07, rz + s)
          scene.add(b1)

          const b2 = new THREE.Mesh(new THREE.PlaneGeometry(0.42, 1.0), stripeMat)
          b2.rotation.x = -Math.PI / 2
          b2.position.set(rx + s, 0.07, rz + side)
          scene.add(b2)
        }
      }
      for (const [lx, lz] of lampOffsets) {
        const lampGroup = new THREE.Group()
        const pole = new THREE.Mesh(new THREE.CylinderGeometry(0.06, 0.08, 2.9, 6), poleMat)
        pole.position.y = 1.45
        lampGroup.add(pole)

        const arm = new THREE.Mesh(new THREE.BoxGeometry(0.5, 0.06, 0.08), poleMat)
        arm.position.set(lx < 0 ? 0.22 : -0.22, 2.9, 0)
        lampGroup.add(arm)

        const bulbMat = new THREE.MeshBasicMaterial({ color: 0xdbe3ea })
        streetLampBulbs.push(bulbMat)
        const bulb = new THREE.Mesh(new THREE.SphereGeometry(0.15, 10, 10), bulbMat)
        bulb.position.set(lx < 0 ? 0.44 : -0.44, 2.82, 0)
        lampGroup.add(bulb)

        lampGroup.position.set(rx + lx, 0.06, rz + lz)
        scene.add(lampGroup)
      }
    }
  }

  // Central civic park with walking paths, benches, pond & animated ripples
  parkMatRef = new THREE.MeshStandardMaterial({ color: 0x76a273, roughness: 0.95 })
  const park = new THREE.Mesh(
    new THREE.BoxGeometry(7.6, 0.14, 7.6),
    parkMatRef
  )
  park.position.set(6, 0.07, -6)
  park.receiveShadow = true
  scene.add(park)

  const pathMat = new THREE.MeshStandardMaterial({ color: 0xd6d2c4, roughness: 0.95 })
  const pathH = new THREE.Mesh(new THREE.BoxGeometry(7.5, 0.04, 0.9), pathMat)
  pathH.position.set(6, 0.15, -6)
  scene.add(pathH)
  const pathV = new THREE.Mesh(new THREE.BoxGeometry(0.9, 0.04, 7.5), pathMat)
  pathV.position.set(6, 0.15, -6)
  scene.add(pathV)

  pondMatRef = new THREE.MeshStandardMaterial({ color: 0x629ec0, roughness: 0.16, metalness: 0.18 })
  const pond = new THREE.Mesh(
    new THREE.CylinderGeometry(2.1, 2.1, 0.08, 32),
    pondMatRef
  )
  pond.position.set(6, 0.15, -6)
  scene.add(pond)

  // Pond ripple rings
  for (let i = 0; i < 2; i++) {
    const rip = new THREE.Mesh(
      new THREE.RingGeometry(0.35, 0.43, 28),
      new THREE.MeshBasicMaterial({ color: 0xe6f4fb, side: THREE.DoubleSide, transparent: true, opacity: 0.6 })
    )
    rip.rotation.x = -Math.PI / 2
    rip.position.set(6, 0.21, -6)
    rip.userData = { phase: i * 0.5 }
    scene.add(rip)
    pondRipples.push(rip)
  }

  // Park benches
  const benchMat = new THREE.MeshStandardMaterial({ color: 0x8b6747, roughness: 0.9 })
  for (const [bx, bz, rot] of [[3.6, -6, Math.PI / 2], [8.4, -6, Math.PI / 2], [6, -3.6, 0], [6, -8.4, 0]]) {
    const bench = new THREE.Mesh(new THREE.BoxGeometry(1.1, 0.22, 0.35), benchMat)
    bench.position.set(bx, 0.28, bz)
    bench.rotation.y = rot
    bench.castShadow = true
    scene.add(bench)
  }

  // Muted, realistic architectural color palette (no neon/vibrant colors)
  const texPairs = [
    { day: createWindowTexture('#e2d8c8', '#5e7385', false, false), night: createWindowTexture('#4c4740', '#263242', true, false) }, // Warm cream stucco
    { day: createWindowTexture('#c8a28c', '#536574', false, false), night: createWindowTexture('#4d3e36', '#263242', true, false) }, // Soft terracotta
    { day: createWindowTexture('#b8c6b8', '#4f6670', false, false), night: createWindowTexture('#3b473e', '#263242', true, false) }, // Sage limestone
    { day: createWindowTexture('#7f9ab0', '#516c84', false, true),  night: createWindowTexture('#2d3a4d', '#1e2c3d', true, true)  }, // Curtain-wall blue glass
    { day: createWindowTexture('#cbb895', '#5d6e7b', false, false), night: createWindowTexture('#4b4335', '#263242', true, false) }, // Travertine ochre
    { day: createWindowTexture('#cfd5db', '#4c6275', false, true),  night: createWindowTexture('#353f4a', '#1e2c3d', true, true)  }, // Cool slate glass
  ]
  const roofMat = new THREE.MeshStandardMaterial({ color: 0x8f9aa5, roughness: 0.88 })
  roofMatRef = roofMat
  const podiumMat = new THREE.MeshStandardMaterial({ color: 0x5c6670, roughness: 0.78 })
  const awningMat = new THREE.MeshStandardMaterial({ color: 0x3b4856, roughness: 0.6, metalness: 0.25 })
  const glassSkylightMat = new THREE.MeshStandardMaterial({ color: 0x7ca1bd, roughness: 0.18, metalness: 0.45 })
  const solarMat = new THREE.MeshStandardMaterial({ color: 0x243e59, roughness: 0.3, metalness: 0.45 })
  const tankMat = new THREE.MeshStandardMaterial({ color: 0x707c87, roughness: 0.55, metalness: 0.28 })
  const gardenMat = new THREE.MeshStandardMaterial({ color: 0x5f8c58, roughness: 0.94 })
  gardenMatRef = gardenMat
  const woodMat = new THREE.MeshStandardMaterial({ color: 0x8d6a4c, roughness: 0.86 })
  const balconyMat = new THREE.MeshStandardMaterial({ color: 0xdfe3e7, roughness: 0.78 })
  const parapetMat = new THREE.MeshStandardMaterial({ color: 0xe2e6ea, roughness: 0.8 })
  const finMat = new THREE.MeshStandardMaterial({ color: 0xbac3cc, roughness: 0.55, metalness: 0.3 })
  const treeTrunkMat = new THREE.MeshStandardMaterial({ color: 0x6b5344, roughness: 0.95 })
  const treeLeafMats = [
    new THREE.MeshStandardMaterial({ color: 0x4f7f52, roughness: 0.9 }),
    new THREE.MeshStandardMaterial({ color: 0x619160, roughness: 0.9 }),
  ]
  treeLeafMatRefs = treeLeafMats

  function addTree(x, z, scale = 1) {
    const g = new THREE.Group()
    const trunk = new THREE.Mesh(new THREE.CylinderGeometry(0.13 * scale, 0.19 * scale, 1.05 * scale, 6), treeTrunkMat)
    trunk.position.y = 0.52 * scale
    trunk.castShadow = true
    g.add(trunk)
    const crown = new THREE.Mesh(
      new THREE.DodecahedronGeometry(0.8 * scale, 0),
      treeLeafMats[Math.abs(Math.round(x + z)) % treeLeafMats.length]
    )
    crown.position.y = 1.48 * scale
    crown.castShadow = true
    g.add(crown)
    g.position.set(x, 0.12, z)
    scene.add(g)
  }

  // Park trees
  addTree(3.2, -3.2, 0.95)
  addTree(8.8, -3.4, 0.88)
  addTree(3.4, -8.8, 1.05)
  addTree(8.6, -8.6, 0.82)

  // Full 6x6 city blocks with 4 detailed 3D architectural archetypes (outer perimeter included)
  padMatRef = new THREE.MeshStandardMaterial({ color: 0xe4e7ea, roughness: 0.92 })
  const blockCenters = [-30, -18, -6, 6, 18, 30]
  for (let bx = 0; bx < blockCenters.length; bx++) {
    for (let bz = 0; bz < blockCenters.length; bz++) {
      const cx = blockCenters[bx]
      const cz = blockCenters[bz]
      if (cx === 6 && cz === -6) continue

      const isOuter = Math.abs(cx) === 30 || Math.abs(cz) === 30
      const padSize = isOuter ? 4.3 : 4.7
      const pad = new THREE.Mesh(
        new THREE.BoxGeometry(padSize, 0.14, padSize),
        padMatRef
      )
      pad.position.set(cx, 0.07, cz)
      pad.receiveShadow = true
      scene.add(pad)

      const seed = Math.abs(Math.sin((bx + 1) * 12.9898 + (bz + 1) * 78.233))
      const dist = Math.hypot(cx, cz)
      const w = (isOuter ? 2.8 : 3.2) + seed * 0.7
      const d = (isOuter ? 2.8 : 3.2) + (1 - seed) * 0.7
      const h = isOuter
        ? Math.max(2.6, 3.4 + seed * 3.6)
        : Math.max(3.2, (9.0 - dist * 0.14) * (0.62 + seed * 0.52))

      const bGroup = new THREE.Group()
      bGroup.position.set(cx, 0.14, cz)

      const archetype = (bx + bz * 2) % 4
      const pair = texPairs[archetype === 0 ? 3 : (bx * 2 + bz * 3) % texPairs.length]
      const wallMat = new THREE.MeshStandardMaterial({ map: pair.day, roughness: archetype === 0 ? 0.35 : 0.68, metalness: archetype === 0 ? 0.32 : 0.08 })
      buildingWallMats.push({ mat: wallMat, dayTex: pair.day, nightTex: pair.night })

      if (archetype === 0) {
        // Archetype 1: Podium + Stepped Glass Curtain-Wall Office Tower with Mullions & Crown
        const podiumH = Math.min(1.3, h * 0.25)
        const podium = new THREE.Mesh(new THREE.BoxGeometry(w, podiumH, d), podiumMat)
        podium.position.y = podiumH / 2
        podium.castShadow = true
        podium.receiveShadow = true
        bGroup.add(podium)

        // Entrance canopy awning
        const awning = new THREE.Mesh(new THREE.BoxGeometry(w * 0.52, 0.1, 0.6), awningMat)
        awning.position.set(0, podiumH * 0.85, d / 2 + 0.25)
        bGroup.add(awning)

        const mainH = h - podiumH
        const towerW = w * 0.88
        const towerD = d * 0.88
        const tower = new THREE.Mesh(new THREE.BoxGeometry(towerW, mainH, towerD), [
          wallMat, wallMat, roofMat, roofMat, wallMat, wallMat,
        ])
        tower.position.y = podiumH + mainH / 2
        tower.castShadow = true
        tower.receiveShadow = true
        bGroup.add(tower)

        // Subtle vertical corner architectural fins
        for (const sx of [-1, 1]) {
          for (const sz of [-1, 1]) {
            const fin = new THREE.Mesh(new THREE.BoxGeometry(0.14, mainH + 0.2, 0.14), finMat)
            fin.position.set(sx * (towerW / 2 + 0.02), podiumH + mainH / 2 + 0.1, sz * (towerD / 2 + 0.02))
            bGroup.add(fin)
          }
        }

        // Upper mechanical penthouse + slender spire
        const crown = new THREE.Mesh(new THREE.BoxGeometry(towerW * 0.6, 0.7, towerD * 0.6), parapetMat)
        crown.position.y = h + 0.35
        crown.castShadow = true
        bGroup.add(crown)
        const spire = new THREE.Mesh(new THREE.CylinderGeometry(0.03, 0.05, 1.3, 6), finMat)
        spire.position.set(0.2, h + 1.25, 0)
        bGroup.add(spire)
      } else if (archetype === 1) {
        // Archetype 2: Residential Apartment Block with Wrap-Around Floor Slabs & Rooftop Tank
        const body = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), [
          wallMat, wallMat, roofMat, roofMat, wallMat, wallMat,
        ])
        body.position.y = h / 2
        body.castShadow = true
        body.receiveShadow = true
        bGroup.add(body)

        // Ground-floor shopfront overhang
        const overhang = new THREE.Mesh(new THREE.BoxGeometry(w + 0.28, 0.14, d + 0.28), awningMat)
        overhang.position.y = 1.15
        bGroup.add(overhang)

        // Multi-level wrap-around balcony slabs
        for (let by = 2.2; by < h - 0.6; by += 1.45) {
          const slab = new THREE.Mesh(new THREE.BoxGeometry(w + 0.32, 0.13, d + 0.32), balconyMat)
          slab.position.y = by
          slab.castShadow = true
          bGroup.add(slab)
        }

        // Roof parapet + stair core + cylindrical water tank
        const parapet = new THREE.Mesh(new THREE.BoxGeometry(w + 0.14, 0.22, d + 0.14), parapetMat)
        parapet.position.y = h + 0.11
        bGroup.add(parapet)

        const stairCore = new THREE.Mesh(new THREE.BoxGeometry(w * 0.34, 0.85, d * 0.34), podiumMat)
        stairCore.position.set(-w * 0.2, h + 0.42, -d * 0.18)
        stairCore.castShadow = true
        bGroup.add(stairCore)

        const tank = new THREE.Mesh(new THREE.CylinderGeometry(0.32, 0.32, 0.72, 12), tankMat)
        tank.position.set(w * 0.24, h + 0.36, d * 0.2)
        tank.castShadow = true
        bGroup.add(tank)
      } else if (archetype === 2) {
        // Archetype 3: Stepped Eco-Commercial Complex with Terrace Garden & Solar Arrays
        const baseH = h * 0.62
        const lower = new THREE.Mesh(new THREE.BoxGeometry(w, baseH, d), [
          wallMat, wallMat, roofMat, roofMat, wallMat, wallMat,
        ])
        lower.position.y = baseH / 2
        lower.castShadow = true
        lower.receiveShadow = true
        bGroup.add(lower)

        // Terrace greenery strip on setback roof
        const terraceLawn = new THREE.Mesh(new THREE.BoxGeometry(w * 0.92, 0.14, d * 0.92), gardenMat)
        terraceLawn.position.y = baseH + 0.07
        bGroup.add(terraceLawn)

        // Stepped upper block
        const upperH = h * 0.38
        const upperW = w * 0.64
        const upperD = d * 0.64
        const upper = new THREE.Mesh(new THREE.BoxGeometry(upperW, upperH, upperD), [
          wallMat, wallMat, roofMat, roofMat, wallMat, wallMat,
        ])
        upper.position.set(-w * 0.14, baseH + upperH / 2, -d * 0.14)
        upper.castShadow = true
        bGroup.add(upper)

        // Solar panels angled on upper roof
        for (const sx of [-0.45, 0.45]) {
          const panel = new THREE.Mesh(new THREE.BoxGeometry(upperW * 0.38, 0.08, upperD * 0.52), solarMat)
          panel.position.set(-w * 0.14 + sx * (upperW * 0.4), baseH + upperH + 0.22, -d * 0.14)
          panel.rotation.x = -0.25
          bGroup.add(panel)
        }

        // Small wooden pergola & shrub on the lower terrace
        const pergola = new THREE.Mesh(new THREE.BoxGeometry(0.95, 0.08, 0.7), woodMat)
        pergola.position.set(w * 0.26, baseH + 0.62, d * 0.24)
        bGroup.add(pergola)
        const shrub = new THREE.Mesh(new THREE.SphereGeometry(0.28, 8, 8), treeLeafMats[1])
        shrub.position.set(w * 0.26, baseH + 0.28, -d * 0.26)
        bGroup.add(shrub)
      } else {
        // Archetype 4: Civic / Heritage Mid-Rise with Ground Colonnade Pillars & Glass Skylight
        const colH = 1.15
        const coreCol = new THREE.Mesh(new THREE.BoxGeometry(w * 0.82, colH, d * 0.82), podiumMat)
        coreCol.position.y = colH / 2
        bGroup.add(coreCol)

        // Corner colonnade pillars
        const pillarGeo = new THREE.BoxGeometry(0.24, colH, 0.24)
        for (const px of [-w * 0.44, w * 0.44]) {
          for (const pz of [-d * 0.44, d * 0.44]) {
            const pillar = new THREE.Mesh(pillarGeo, parapetMat)
            pillar.position.set(px, colH / 2, pz)
            pillar.castShadow = true
            bGroup.add(pillar)
          }
        }

        const upperH = h - colH
        const body = new THREE.Mesh(new THREE.BoxGeometry(w, upperH, d), [
          wallMat, wallMat, roofMat, roofMat, wallMat, wallMat,
        ])
        body.position.y = colH + upperH / 2
        body.castShadow = true
        body.receiveShadow = true
        bGroup.add(body)

        // Crisp cornice band + central glass skylight atrium
        const cornice = new THREE.Mesh(new THREE.BoxGeometry(w + 0.24, 0.22, d + 0.24), parapetMat)
        cornice.position.y = h + 0.11
        cornice.castShadow = true
        bGroup.add(cornice)

        const skylight = new THREE.Mesh(new THREE.BoxGeometry(w * 0.48, 0.36, d * 0.48), glassSkylightMat)
        skylight.position.y = h + 0.3
        bGroup.add(skylight)
      }

      scene.add(bGroup)

      if ((bx + bz) % 2 === 1) {
        addTree(cx - (padSize / 2 + 0.45), cz + (padSize / 2 + 0.45), 0.7)
        addTree(cx + (padSize / 2 + 0.45), cz - (padSize / 2 + 0.45), 0.65)
      }
    }
  }
}

function createSanitationTruck() {
  const g = new THREE.Group()
  const whiteMat = new THREE.MeshStandardMaterial({ color: 0xf4f6f8, roughness: 0.38, metalness: 0.08 })
  const ecoGreenMat = new THREE.MeshStandardMaterial({ color: 0x2a7d52, roughness: 0.45, metalness: 0.05 })
  const darkMetalMat = new THREE.MeshStandardMaterial({ color: 0x2c333c, roughness: 0.55, metalness: 0.45 })
  const chromeMat = new THREE.MeshStandardMaterial({ color: 0xcbd5e1, roughness: 0.25, metalness: 0.78 })
  const glassMat = new THREE.MeshStandardMaterial({ color: 0x2e4356, roughness: 0.14, metalness: 0.55 })
  const wheelMat = new THREE.MeshStandardMaterial({ color: 0x1a1e24, roughness: 0.92 })
  const rimMat = new THREE.MeshStandardMaterial({ color: 0xd1d5db, roughness: 0.3, metalness: 0.7 })
  const tailMat = new THREE.MeshBasicMaterial({ color: 0xdc2626 })
  const beaconMat = new THREE.MeshBasicMaterial({ color: 0xf59e0b })
  const hlMatL = new THREE.MeshBasicMaterial({ color: 0xe0f2fe })
  const hlMatR = new THREE.MeshBasicMaterial({ color: 0xe0f2fe })

  // Heavy-duty ladder frame chassis
  const chassis = new THREE.Mesh(new THREE.BoxGeometry(1.16, 0.22, 2.75), darkMetalMat)
  chassis.position.set(0, 0.28, -0.05)
  chassis.castShadow = true
  g.add(chassis)

  // Front chrome bumper & lower air dam
  const bumper = new THREE.Mesh(new THREE.BoxGeometry(1.24, 0.18, 0.18), chromeMat)
  bumper.position.set(0, 0.32, 1.34)
  bumper.castShadow = true
  g.add(bumper)

  // Cab (front +Z) — crisp modern cab-over municipal truck silhouette
  const cab = new THREE.Mesh(new THREE.BoxGeometry(1.16, 0.94, 0.92), whiteMat)
  cab.position.set(0, 0.84, 0.86)
  cab.castShadow = true
  cab.receiveShadow = true
  g.add(cab)

  // Cab roof fairing
  const fairing = new THREE.Mesh(new THREE.BoxGeometry(1.06, 0.14, 0.72), whiteMat)
  fairing.position.set(0, 1.36, 0.76)
  g.add(fairing)

  // Front radiator grille + center emblem bar
  const grille = new THREE.Mesh(new THREE.BoxGeometry(0.76, 0.28, 0.05), darkMetalMat)
  grille.position.set(0, 0.58, 1.32)
  g.add(grille)
  const grilleBar = new THREE.Mesh(new THREE.BoxGeometry(0.72, 0.05, 0.06), ecoGreenMat)
  grilleBar.position.set(0, 0.58, 1.33)
  g.add(grilleBar)

  // Front windshield
  const windshield = new THREE.Mesh(new THREE.BoxGeometry(1.02, 0.38, 0.06), glassMat)
  windshield.position.set(0, 1.0, 1.31)
  g.add(windshield)

  // Side cab windows
  const sideWinGeo = new THREE.BoxGeometry(0.05, 0.34, 0.48)
  const winL = new THREE.Mesh(sideWinGeo, glassMat)
  winL.position.set(-0.57, 1.0, 0.92)
  g.add(winL)
  const winR = new THREE.Mesh(sideWinGeo, glassMat)
  winR.position.set(0.57, 1.0, 0.92)
  g.add(winR)

  // Side mirrors on brackets
  const mirrorGeo = new THREE.BoxGeometry(0.08, 0.22, 0.06)
  const armGeo = new THREE.BoxGeometry(0.14, 0.03, 0.03)
  for (const side of [-1, 1]) {
    const arm = new THREE.Mesh(armGeo, darkMetalMat)
    arm.position.set(side * 0.62, 1.0, 1.12)
    g.add(arm)
    const mirror = new THREE.Mesh(mirrorGeo, darkMetalMat)
    mirror.position.set(side * 0.68, 0.96, 1.12)
    g.add(mirror)
  }

  // Headlights + subtle amber corner turn signals
  const hlL = new THREE.Mesh(new THREE.BoxGeometry(0.2, 0.12, 0.06), hlMatL)
  hlL.position.set(-0.42, 0.54, 1.32)
  g.add(hlL)
  const hlR = new THREE.Mesh(new THREE.BoxGeometry(0.2, 0.12, 0.06), hlMatR)
  hlR.position.set(0.42, 0.54, 1.32)
  g.add(hlR)

  // Rear compactor body (cargo bed)
  const bed = new THREE.Mesh(new THREE.BoxGeometry(1.22, 1.12, 1.72), whiteMat)
  bed.position.set(0, 0.93, -0.52)
  bed.castShadow = true
  bed.receiveShadow = true
  g.add(bed)

  // Eco-green municipal livery stripe wrapping sides
  const stripe = new THREE.Mesh(new THREE.BoxGeometry(1.25, 0.28, 1.66), ecoGreenMat)
  stripe.position.set(0, 0.84, -0.52)
  g.add(stripe)

  // Structural side ribs on compactor body
  const ribGeo = new THREE.BoxGeometry(1.24, 0.05, 0.06)
  for (const rz of [-1.05, -0.65, -0.25, 0.1]) {
    const rib = new THREE.Mesh(ribGeo, chromeMat)
    rib.position.set(0, 1.48, rz)
    g.add(rib)
  }

  // Sloped rear compactor hopper tailgate
  const hopper = new THREE.Mesh(new THREE.BoxGeometry(1.16, 0.86, 0.28), ecoGreenMat)
  hopper.position.set(0, 0.82, -1.42)
  hopper.rotation.x = 0.18
  hopper.castShadow = true
  g.add(hopper)

  // Red taillights
  const tlL = new THREE.Mesh(new THREE.BoxGeometry(0.18, 0.1, 0.05), tailMat)
  tlL.position.set(-0.44, 0.48, -1.56)
  g.add(tlL)
  const tlR = new THREE.Mesh(new THREE.BoxGeometry(0.18, 0.1, 0.05), tailMat)
  tlR.position.set(0.44, 0.48, -1.56)
  g.add(tlR)

  // Roof amber lightbar mount + beacon
  const barMount = new THREE.Mesh(new THREE.BoxGeometry(0.56, 0.06, 0.16), darkMetalMat)
  barMount.position.set(0, 1.45, 0.84)
  g.add(barMount)
  const beacon = new THREE.Mesh(new THREE.BoxGeometry(0.48, 0.12, 0.12), beaconMat)
  beacon.position.set(0, 1.52, 0.84)
  g.add(beacon)

  // 6 Realistic Wheels (front steer axle + tandem rear axles) with alloy rims
  const wheelGeo = new THREE.CylinderGeometry(0.24, 0.24, 0.19, 16)
  const rimGeo = new THREE.CylinderGeometry(0.12, 0.12, 0.21, 12)
  const axlePositions = [
    [-0.58, 0.88], [0.58, 0.88],
    [-0.58, -0.45], [0.58, -0.45],
    [-0.58, -1.0], [0.58, -1.0],
  ]
  for (const [wx, wz] of axlePositions) {
    const wheel = new THREE.Mesh(wheelGeo, wheelMat)
    wheel.rotation.z = Math.PI / 2
    wheel.position.set(wx, 0.24, wz)
    wheel.castShadow = true
    g.add(wheel)

    const rim = new THREE.Mesh(rimGeo, rimMat)
    rim.rotation.z = Math.PI / 2
    rim.position.set(wx, 0.24, wz)
    g.add(rim)
  }

  return { group: g, beacon, headlights: [hlL, hlR] }
}

function buildSmartBins() {
  for (const obj of binMeshes.values()) scene.remove(obj.group)
  binMeshes.clear()

  for (const b of mappedBins.value) {
    const { x, z } = b.slot
    const group = new THREE.Group()
    group.position.set(x, 0.06, z)

    const apron = new THREE.Mesh(
      new THREE.CylinderGeometry(1.75, 1.85, 0.16, 24),
      new THREE.MeshStandardMaterial({ color: 0x262c34, roughness: 0.82 })
    )
    apron.position.y = 0.08
    apron.receiveShadow = true
    group.add(apron)

    const shell = new THREE.Mesh(
      new THREE.CylinderGeometry(0.95, 0.95, 4.8, 20),
      new THREE.MeshStandardMaterial({ color: 0x64748b, transparent: true, opacity: 0.22, roughness: 0.35 })
    )
    shell.position.y = 2.55
    group.add(shell)

    const fill = Math.max(4, b.displayFill)
    const barH = (fill / 100) * 4.6
    const fillBar = new THREE.Mesh(
      new THREE.CylinderGeometry(0.76, 0.76, 1, 20),
      new THREE.MeshStandardMaterial({ color: statusHex(b.displayFill), roughness: 0.4, metalness: 0.1 })
    )
    fillBar.scale.y = barH
    fillBar.position.y = 0.18 + barH / 2
    fillBar.castShadow = true
    group.add(fillBar)

    const halo = new THREE.Mesh(
      new THREE.RingGeometry(1.9, 2.35, 32),
      new THREE.MeshBasicMaterial({ color: statusHex(b.displayFill), side: THREE.DoubleSide, transparent: true, opacity: 0.78 })
    )
    halo.rotation.x = -Math.PI / 2
    halo.position.y = 0.12
    group.add(halo)

    const hitMesh = new THREE.Mesh(
      new THREE.CylinderGeometry(1.8, 1.8, 5.2, 12),
      new THREE.MeshBasicMaterial({ transparent: true, opacity: 0 })
    )
    hitMesh.position.y = 2.6
    hitMesh.userData = { binId: b.binId }
    group.add(hitMesh)

    scene.add(group)
    binMeshes.set(b.binId, { group, fillBar, halo, hitMesh, pos: { x, z } })
  }
}

function updateBinVisuals() {
  for (const b of mappedBins.value) {
    const entry = binMeshes.get(b.binId)
    if (!entry) continue
    const barH = Math.max(0.2, (b.displayFill / 100) * 4.6)
    entry.fillBar.scale.y = barH
    entry.fillBar.position.y = 0.18 + barH / 2
    const hex = statusHex(b.displayFill)
    entry.fillBar.material.color.setHex(hex)
    entry.halo.material.color.setHex(hex)
  }
}

function buildCrewTrucks() {
  crewTrucks.forEach(c => scene.remove(c.group))
  crewTrucks.length = 0

  // Spread starting depots far apart on outer 2-lane road shoulders so trucks never spawn overlapping
  const homes = [
    { x: -24, z: 12 },
    { x:  24, z: 0  },
    { x:   0, z: 24 },
  ]
  const count = Math.max(1, Math.min(3, props.workers.length || 3))
  for (let i = 0; i < count; i++) {
    const t = createSanitationTruck()
    t.group.position.set(homes[i].x, 0.06, homes[i].z)
    scene.add(t.group)
    crewTrucks.push({ ...t, home: homes[i], username: props.workers[i]?.username || `worker${i + 1}` })
  }
}

function updateProjectedLabels() {
  if (!camera || !containerRef.value) return
  const w = containerRef.value.clientWidth
  const h = containerRef.value.clientHeight
  const vec = new THREE.Vector3()

  const bTags = []
  for (const b of mappedBins.value) {
    const entry = binMeshes.get(b.binId)
    if (!entry) continue
    vec.set(entry.pos.x, 5.7, entry.pos.z)
    vec.project(camera)
    if (vec.z > 1) continue
    bTags.push({
      id: b.binId,
      label: `${b.shortName} · ${Math.round(b.displayFill)}%`,
      color: statusCss(b.displayFill),
      x: (vec.x * 0.5 + 0.5) * w,
      y: (-vec.y * 0.5 + 0.5) * h,
      bin: b,
    })
  }
  projectedBinTags.value = bTags

  const cTags = []
  for (const c of crewTrucks) {
    vec.set(c.group.position.x, 2.2, c.group.position.z)
    vec.project(camera)
    if (vec.z > 1) continue
    cTags.push({
      id: c.username,
      label: c.username,
      x: (vec.x * 0.5 + 0.5) * w,
      y: (-vec.y * 0.5 + 0.5) * h,
    })
  }
  projectedCrewTags.value = cTags
}

function focusOnBin(bin) {
  selectedBin.value = bin
  selectedWorker.value = ''
  const entry = binMeshes.get(bin.binId)
  if (!entry || !camera || !controls) return
  cameraTargetPos = new THREE.Vector3(entry.pos.x + 12, 13, entry.pos.z + 12)
  cameraTargetLook = new THREE.Vector3(entry.pos.x, 1.8, entry.pos.z)
  if (reducedMotion) {
    camera.position.copy(cameraTargetPos)
    controls.target.copy(cameraTargetLook)
    controls.update()
    cameraTargetPos = null
    cameraTargetLook = null
  }
}

function resetView() {
  stopTour()
  activeTruckRef = null
  cameraTargetPos = new THREE.Vector3(36, 30, 36)
  cameraTargetLook = new THREE.Vector3(0, 0, 0)
}

function stopTour() {
  touring.value = false
  if (tourTimer) { clearTimeout(tourTimer); tourTimer = null }
}

function runTourStep() {
  if (!touring.value || mappedBins.value.length === 0) { stopTour(); return }
  const sorted = [...mappedBins.value].sort((a, b) => b.displayFill - a.displayFill)
  focusOnBin(sorted[tourIdx % sorted.length])
  tourIdx++
  tourTimer = setTimeout(runTourStep, reducedMotion ? 2200 : 4000)
}

function toggleTour() {
  if (touring.value) stopTour()
  else {
    stopDemo()
    tourIdx = 0
    touring.value = true
    runTourStep()
  }
}

function sleep(ms) { return new Promise(r => setTimeout(r, ms)) }

function stopDemo() {
  demoCancelled = true
  demoRunning.value = false
  activeTruckRef = null
  if (activeRouteLine) { scene?.remove(activeRouteLine); activeRouteLine = null }
  if (activeWorkRing) { scene?.remove(activeWorkRing); activeWorkRing = null }
}

// Returns an unobstructed camera position centered inside the open 7.2-wide road corridor
function nearestRoadOffset(val) {
  let best = ROAD_OFFSETS[0]
  let bestDiff = Math.abs(val - best)
  for (const r of ROAD_OFFSETS) {
    const d = Math.abs(val - r)
    if (d < bestDiff) { best = r; bestDiff = d }
  }
  return best
}

function getRoadAlignedCamPos(tx, tz, yaw, dist, height) {
  const fwdX = Math.sin(yaw)
  const fwdZ = Math.cos(yaw)
  if (Math.abs(fwdX) >= Math.abs(fwdZ)) {
    const roadZ = nearestRoadOffset(tz)
    return new THREE.Vector3(tx + Math.sign(fwdX || 1) * dist, height, roadZ)
  }
  const roadX = nearestRoadOffset(tx)
  return new THREE.Vector3(roadX, height, tz + Math.sign(fwdZ || 1) * dist)
}

// Cinematic Drone Demo:
// 1. Entire City View -> 2. Unobstructed Focus on Worker Truck -> 3. High Road-Aligned Drone Follow
// -> 4. Ground-Level Front Face Reveal (inside road corridor) -> 5. Clean & Before/After Card (4.5s hold) -> 6. Lift Back to Drone View
async function runLiveDemo() {
  if (demoRunning.value) { stopDemo(); return }
  if (mappedBins.value.length === 0 || crewTrucks.length === 0) return
  stopTour()
  demoCancelled = false
  demoRunning.value = true

  let idx = 0
  while (!demoCancelled) {
    const b = mappedBins.value[idx % mappedBins.value.length]
    const truck = crewTrucks[idx % crewTrucks.length]
    idx++

    // 1. Start from ENTIRE CITY wide drone view well above all outer-ring rooftops
    activeTruckRef = null
    verificationCard.value = null
    simOverrides.value = { ...simOverrides.value, [b.binId]: 95 }
    updateBinVisuals()
    cameraTargetPos = new THREE.Vector3(52, 46, 52)
    cameraTargetLook = new THREE.Vector3(0, 0, 0)
    statusText.value = `Entire city view · Issue reported at ${b.binName} (95%)`
    await sleep(reducedMotion ? 800 : 2000)
    if (demoCancelled) break

    // 2. Focus cleanly on the specific worker truck straight down its open road corridor (no building blockage)
    const tPos = truck.group.position
    cameraTargetPos = getRoadAlignedCamPos(tPos.x, tPos.z, truck.group.rotation.y, 8.5, 5.5)
    cameraTargetLook = new THREE.Vector3(tPos.x, 1.15, tPos.z)
    statusText.value = `Assigning ${truck.username} to ${b.binName}...`
    await sleep(reducedMotion ? 700 : 2000)
    if (demoCancelled) break

    // 3. Draw 2-lane road-following path & drive SLOWLY with elevated drone view following the truck
    const target = binMeshes.get(b.binId).pos
    const waypoints = computeRoadPath(
      { x: truck.group.position.x, z: truck.group.position.z },
      target
    )
    const linePts = waypoints.map(p => new THREE.Vector3(p.x, 0.25, p.z))
    if (activeRouteLine) scene.remove(activeRouteLine)
    activeRouteLine = new THREE.Line(
      new THREE.BufferGeometry().setFromPoints(linePts),
      new THREE.LineDashedMaterial({ color: 0x2563eb, dashSize: 1.2, gapSize: 0.7 })
    )
    activeRouteLine.computeLineDistances()
    scene.add(activeRouteLine)

    // Enable smooth elevated drone follow during the journey
    activeTruckRef = truck
    const prevFollow = followCam.value
    followCam.value = true
    statusText.value = `Drone tracking ${truck.username} along 2-lane road to ${b.binName}...`

    for (let s = 0; s < waypoints.length - 1; s++) {
      if (demoCancelled) break
      const a = waypoints[s]
      const c = waypoints[s + 1]
      const dx = c.x - a.x
      const dz = c.z - a.z
      const dist = Math.hypot(dx, dz)
      if (dist < 0.05) continue
      const yawSeg = Math.atan2(dx, dz)
      truck.group.rotation.y = yawSeg

      // Right-hand lane offset inside the 7.2-wide 2-lane road; smoothly shifts lane to pass parked trucks with zero delay
      const baseLane = 1.65
      const perpX = -dz / dist
      const perpZ = dx / dist
      let currentLane = baseLane

      const segSteps = reducedMotion ? 1 : Math.max(24, Math.round(dist * 4.5))
      for (let k = 1; k <= segSteps; k++) {
        if (demoCancelled) break
        const t = k / segSteps
        const centerX = a.x + dx * t
        const centerZ = a.z + dz * t

        // Choose the clearest lane immediately (no blocking wait!)
        const desiredLane = (() => {
          const candidates = [baseLane, -baseLane, baseLane + 1.25, -baseLane - 1.25]
          for (const lane of candidates) {
            const cx = centerX + perpX * lane
            const cz = centerZ + perpZ * lane
            const clear = !crewTrucks.some(other =>
              other !== truck && Math.hypot(other.group.position.x - cx, other.group.position.z - cz) < 3.4
            )
            if (clear) return lane
          }
          return baseLane
        })()

        // Smooth lateral steering transition between lanes
        currentLane += (desiredLane - currentLane) * 0.28
        truck.group.position.x = centerX + perpX * currentLane
        truck.group.position.z = centerZ + perpZ * currentLane
        await sleep(reducedMotion ? 160 : 52)
      }
    }
    if (demoCancelled) break

    // 4. Swoop down to GROUND LEVEL directly inside the open road corridor showing the full FRONT FACE of the truck
    followCam.value = false
    activeTruckRef = null
    const yaw = truck.group.rotation.y
    const tx = truck.group.position.x
    const tz = truck.group.position.z
    cameraTargetPos = getRoadAlignedCamPos(tx, tz, yaw, 7.2, 2.6)
    cameraTargetLook = new THREE.Vector3(tx, 1.25, tz)
    selectedBin.value = b

    // Show amber cleaning ring while verifying (6.5 seconds work duration, within 5–8s)
    if (activeWorkRing) scene.remove(activeWorkRing)
    activeWorkRing = new THREE.Mesh(
      new THREE.RingGeometry(2.45, 2.95, 32),
      new THREE.MeshBasicMaterial({ color: 0xd49027, side: THREE.DoubleSide, transparent: true, opacity: 0.85 })
    )
    activeWorkRing.rotation.x = -Math.PI / 2
    activeWorkRing.position.set(target.x, 0.2, target.z)
    scene.add(activeWorkRing)

    const workSeconds = reducedMotion ? 1 : 6
    for (let sec = workSeconds; sec > 0; sec--) {
      if (demoCancelled) break
      statusText.value = `${truck.username} cleaning ${b.binName} · Verifying photo (${sec}s remaining)`
      await sleep(1000)
    }
    if (demoCancelled) break

    // 5. Shrink bin to 0% & show Before/After verification card
    const shrinkSteps = reducedMotion ? 1 : 16
    for (let k = 1; k <= shrinkSteps; k++) {
      if (demoCancelled) break
      simOverrides.value = { ...simOverrides.value, [b.binId]: Math.round(95 * (1 - k / shrinkSteps)) }
      updateBinVisuals()
      await sleep(reducedMotion ? 180 : 75)
    }
    simOverrides.value = { ...simOverrides.value, [b.binId]: 0 }
    updateBinVisuals()
    cleanedCount.value++
    pointsAwarded.value += 10
    verificationCard.value = { binName: b.binName, before: 95, after: 0, worker: truck.username }
    statusText.value = `Verified ${b.binName} · Before: 95% → After: 0% (+10 Green Points)`
    if (activeRouteLine) { scene.remove(activeRouteLine); activeRouteLine = null }
    if (activeWorkRing) { scene.remove(activeWorkRing); activeWorkRing = null }
    await sleep(reducedMotion ? 900 : 4500)
    if (demoCancelled) break

    // 6. Lift smoothly BACK UP to high unobstructed drone-level view above all rooftops
    verificationCard.value = null
    selectedBin.value = null
    cameraTargetPos = new THREE.Vector3(tx + 16, 40, tz + 16)
    cameraTargetLook = new THREE.Vector3(tx, 0, tz)
    statusText.value = `Returning to drone overview · Next dispatch queued`
    followCam.value = prevFollow
    await sleep(reducedMotion ? 700 : 2000)
  }
}

function assignFromCard() {
  if (!selectedBin.value || !selectedWorker.value) return
  emit('assign-worker', { bin: selectedBin.value, workerName: selectedWorker.value })
  statusText.value = `Assigned ${selectedWorker.value} to ${selectedBin.value.binName}`
  selectedWorker.value = ''
}

function onCanvasClick(e) {
  if (!renderer || !camera || !raycaster) return
  const rect = renderer.domElement.getBoundingClientRect()
  pointer.x = ((e.clientX - rect.left) / rect.width) * 2 - 1
  pointer.y = -((e.clientY - rect.top) / rect.height) * 2 + 1
  raycaster.setFromCamera(pointer, camera)
  const targets = [...binMeshes.values()].map(b => b.hitMesh)
  const hits = raycaster.intersectObjects(targets, false)
  if (hits.length > 0) {
    const binId = hits[0].object.userData.binId
    const match = mappedBins.value.find(b => b.binId === binId)
    if (match) {
      stopTour()
      focusOnBin(match)
    }
  }
}

function onResize() {
  if (!containerRef.value || !renderer || !camera) return
  const w = containerRef.value.clientWidth
  const h = containerRef.value.clientHeight
  if (!w || !h) return
  camera.aspect = w / h
  camera.updateProjectionMatrix()
  renderer.setSize(w, h)
}

async function toggleFullscreen() {
  if (!rootRef.value) return
  if (document.fullscreenElement === rootRef.value) {
    try {
      await document.exitFullscreen()
    } catch {
      isFullscreen.value = false
    }
    return
  }
  if (isFullscreen.value) {
    isFullscreen.value = false
    await nextTick()
    onResize()
    return
  }
  try {
    if (rootRef.value.requestFullscreen) {
      await rootRef.value.requestFullscreen()
    } else {
      isFullscreen.value = true
    }
  } catch {
    isFullscreen.value = true
  }
  await nextTick()
  onResize()
}

function onFullscreenChange() {
  isFullscreen.value = document.fullscreenElement === rootRef.value
  nextTick(() => onResize())
}

function onKeyDown(e) {
  if (e.key === 'Escape' && isFullscreen.value && !document.fullscreenElement) {
    isFullscreen.value = false
    nextTick(() => onResize())
  }
}

watch(isFullscreen, () => {
  nextTick(() => {
    onResize()
    setTimeout(onResize, 120)
  })
})

watch([timeOfDay, cityTheme, weather], () => applyEnvironmentState())
watch(() => props.bins, () => { if (scene) buildSmartBins() }, { deep: true })

onMounted(async () => {
  document.addEventListener('fullscreenchange', onFullscreenChange)
  window.addEventListener('keydown', onKeyDown)
  reducedMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches || false
  if (!hasWebGL()) {
    webglSupported.value = false
    return
  }

  try {
    THREE = await import('three')
    const ctrlMod = await import('three/examples/jsm/controls/OrbitControls.js')
    OrbitControls = ctrlMod.OrbitControls

    const w = containerRef.value.clientWidth
    const h = containerRef.value.clientHeight

    scene = new THREE.Scene()
    scene.background = new THREE.Color(0xdbe5ef)
    scene.fog = new THREE.Fog(0xdbe5ef, 75, 165)

    camera = new THREE.PerspectiveCamera(42, w / h, 0.5, 250)
    camera.position.set(42, 34, 42)

    renderer = new THREE.WebGLRenderer({ antialias: true })
    renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2))
    renderer.setSize(w, h)
    renderer.shadowMap.enabled = true
    renderer.shadowMap.type = THREE.PCFSoftShadowMap
    containerRef.value.appendChild(renderer.domElement)

    controls = new OrbitControls(camera, renderer.domElement)
    controls.enableDamping = true
    controls.dampingFactor = 0.06
    controls.maxPolarAngle = Math.PI / 2.15
    controls.minDistance = 12
    controls.maxDistance = 88
    controls.addEventListener('start', () => {
      cameraTargetPos = null
      cameraTargetLook = null
      if (touring.value) stopTour()
    })

    hemiLight = new THREE.HemisphereLight(0xf8fbff, 0x8f99a3, 0.95)
    scene.add(hemiLight)

    sunLight = new THREE.DirectionalLight(0xfff8eb, 1.2)
    sunLight.position.set(28, 44, 22)
    sunLight.castShadow = true
    sunLight.shadow.mapSize.width = 1024
    sunLight.shadow.mapSize.height = 1024
    sunLight.shadow.camera.left = -42
    sunLight.shadow.camera.right = 42
    sunLight.shadow.camera.top = 42
    sunLight.shadow.camera.bottom = -42
    scene.add(sunLight)

    raycaster = new THREE.Raycaster()
    pointer = new THREE.Vector2()

    buildCityEnvironment()
    buildWeatherSystems()
    buildSmartBins()
    buildCrewTrucks()
    applyEnvironmentState()

    renderer.domElement.addEventListener('click', onCanvasClick)
    window.addEventListener('resize', onResize)

    const start = performance.now()
    const animate = (now) => {
      rafId = requestAnimationFrame(animate)
      const t = (now - start) / 1000

      // Elevated unobstructed drone follow-cam trailing smoothly above & behind the truck
      if (followCam.value && activeTruckRef) {
        const tp = activeTruckRef.group.position
        const yaw = activeTruckRef.group.rotation.y
        const desiredLook = new THREE.Vector3(tp.x, 1.0, tp.z)
        const desiredPos = new THREE.Vector3(
          tp.x - Math.sin(yaw) * 12,
          24,
          tp.z - Math.cos(yaw) * 12
        )
        camera.position.lerp(desiredPos, 0.045)
        controls.target.lerp(desiredLook, 0.07)
      } else if (cameraTargetPos && cameraTargetLook) {
        camera.position.lerp(cameraTargetPos, 0.045)
        controls.target.lerp(cameraTargetLook, 0.06)
        if (camera.position.distanceTo(cameraTargetPos) < 0.25) {
          cameraTargetPos = null
          cameraTargetLook = null
        }
      }

      if (!reducedMotion) {
        // Gentle pulse on critical red halos
        for (const b of mappedBins.value) {
          if (b.displayFill > 80) {
            const entry = binMeshes.get(b.binId)
            if (entry) {
              const s = 1 + Math.sin(t * 4) * 0.14
              entry.halo.scale.set(s, s, 1)
            }
          }
        }
        // Subtle flashing amber roof beacon on sanitation trucks
        const blinkOn = Math.sin(t * 8) > 0
        for (const truck of crewTrucks) {
          truck.beacon.material.color.setHex(blinkOn ? 0xfbbf24 : 0x78490a)
        }
        // Animated ripples on central park pond (faster in rain, paused on snow ice)
        const rippleSpeed = weather.value === 'RAIN' ? 0.9 : 0.35
        for (const rip of pondRipples) {
          if (weather.value === 'SNOW') {
            rip.visible = false
          } else {
            rip.visible = true
            const p = (t * rippleSpeed + rip.userData.phase) % 1
            const sc = 0.7 + p * 3.8
            rip.scale.set(sc, sc, 1)
            rip.material.opacity = (1 - p) * (weather.value === 'RAIN' ? 0.72 : 0.55)
          }
        }

        // Realistic falling rain animation
        if (weather.value === 'RAIN' && rainLines && rainPositions) {
          for (let i = 0; i < RAIN_COUNT; i++) {
            const idx = i * 6
            rainPositions[idx + 1] -= 0.95
            rainPositions[idx + 4] -= 0.95
            rainPositions[idx] += 0.08
            rainPositions[idx + 3] += 0.08
            if (rainPositions[idx + 4] < 0) {
              const rx = (Math.random() - 0.5) * 90
              const rz = (Math.random() - 0.5) * 90
              const ry = 36 + Math.random() * 10
              rainPositions[idx] = rx
              rainPositions[idx + 1] = ry
              rainPositions[idx + 2] = rz
              rainPositions[idx + 3] = rx + 0.18
              rainPositions[idx + 4] = ry - 1.35
              rainPositions[idx + 5] = rz + 0.08
            }
          }
          rainLines.geometry.attributes.position.needsUpdate = true
        }

        // Realistic drifting winter snow animation
        if (weather.value === 'SNOW' && snowPoints && snowPositions) {
          for (let i = 0; i < SNOW_COUNT; i++) {
            const idx = i * 3
            snowPositions[idx] += Math.sin(t * 0.8 + i) * 0.025
            snowPositions[idx + 1] -= 0.075
            snowPositions[idx + 2] += Math.cos(t * 0.6 + i * 0.7) * 0.02
            if (snowPositions[idx + 1] < 0) {
              snowPositions[idx] = (Math.random() - 0.5) * 90
              snowPositions[idx + 1] = 36 + Math.random() * 6
              snowPositions[idx + 2] = (Math.random() - 0.5) * 90
            }
          }
          snowPoints.geometry.attributes.position.needsUpdate = true
        }
      }

      controls.update()
      renderer.render(scene, camera)
      updateProjectedLabels()
    }
    rafId = requestAnimationFrame(animate)
  } catch {
    webglSupported.value = false
  }
})

onUnmounted(() => {
  stopTour()
  stopDemo()
  if (rafId) cancelAnimationFrame(rafId)
  window.removeEventListener('resize', onResize)
  document.removeEventListener('fullscreenchange', onFullscreenChange)
  window.removeEventListener('keydown', onKeyDown)
  if (renderer) {
    renderer.domElement?.removeEventListener('click', onCanvasClick)
    renderer.dispose()
  }
})
</script>

<template>
  <section
    ref="rootRef"
    :class="isFullscreen
      ? 'fixed inset-0 z-50 rounded-none border-0 flex flex-col w-screen h-screen'
      : 'border border-hairline rounded-xl'"
    class="bg-surface overflow-hidden">
    <!-- Top toolbar -->
    <div class="px-5 py-4 border-b border-hairline flex flex-wrap items-center justify-between gap-3 shrink-0">
      <div>
        <div class="flex flex-wrap items-center gap-2">
          <h2 class="text-sm font-medium text-ink">Virtual 3D city</h2>
          <span class="text-[11px] px-2 py-0.5 rounded border border-amber/30 bg-amber-muted text-amber font-medium">
            Simulated digital twin
          </span>
        </div>
        <p class="text-xs text-ink-muted mt-0.5">{{ statusText }}</p>
      </div>

      <div class="flex flex-wrap items-center gap-2">
        <!-- Light / Dark Mode toggle -->
        <div v-if="webglSupported" class="inline-flex items-center p-0.5 rounded-lg bg-surface-deep border border-hairline">
          <button
            @click="setCityTheme('LIGHT')"
            :class="cityTheme === 'LIGHT' ? 'bg-surface-raised text-ink' : 'text-ink-muted hover:text-ink-secondary'"
            class="h-7 px-2.5 rounded-md text-[11px] font-medium transition-colors">
            Light
          </button>
          <button
            @click="setCityTheme('DARK')"
            :class="cityTheme === 'DARK' ? 'bg-surface-raised text-ink' : 'text-ink-muted hover:text-ink-secondary'"
            class="h-7 px-2.5 rounded-md text-[11px] font-medium transition-colors">
            Dark
          </button>
        </div>

        <!-- Weather / Season switcher -->
        <div v-if="webglSupported" class="inline-flex items-center p-0.5 rounded-lg bg-surface-deep border border-hairline">
          <button
            v-for="s in [{ id: 'CLEAR', label: 'Clear' }, { id: 'RAIN', label: 'Rain' }, { id: 'SNOW', label: 'Snow' }]"
            :key="s.id"
            @click="weather = s.id"
            :class="weather === s.id ? 'bg-surface-raised text-ink' : 'text-ink-muted hover:text-ink-secondary'"
            class="h-7 px-2.5 rounded-md text-[11px] font-medium transition-colors">
            {{ s.label }}
          </button>
        </div>

        <button
          v-if="webglSupported"
          @click="followCam = !followCam"
          :class="followCam ? 'border-slate-blue/50 bg-slate-blue-muted text-slate-blue' : 'border-hairline bg-surface-raised text-ink-secondary hover:text-ink'"
          class="h-8 px-2.5 rounded-lg border text-xs font-medium inline-flex items-center gap-1.5 transition-colors">
          <Video :size="13" :stroke-width="1.5" />
          <span>Follow cam</span>
        </button>

        <button
          v-if="webglSupported && mappedBins.length > 0"
          @click="runLiveDemo"
          class="h-8 px-3 rounded-lg border text-xs font-medium inline-flex items-center gap-1.5 transition-colors"
          :class="demoRunning
            ? 'border-danger/40 bg-danger-muted text-danger'
            : 'border-sage/40 bg-sage-muted text-sage hover:border-sage/70'">
          <Square v-if="demoRunning" :size="12" :stroke-width="1.5" />
          <Sparkles v-else :size="13" :stroke-width="1.5" />
          <span>{{ demoRunning ? 'Stop demo' : 'Run live demo' }}</span>
        </button>

        <button
          v-if="webglSupported"
          @click="toggleTour"
          class="h-8 px-3 rounded-lg border text-xs font-medium inline-flex items-center gap-1.5 transition-colors"
          :class="touring
            ? 'border-danger/40 bg-danger-muted text-danger'
            : 'border-hairline bg-surface-raised text-ink hover:border-hairline-strong'">
          <Square v-if="touring" :size="12" :stroke-width="1.5" />
          <Play v-else :size="12" :stroke-width="1.5" />
          <span>{{ touring ? 'Stop' : 'City tour' }}</span>
        </button>

        <button
          v-if="webglSupported"
          @click="resetView"
          title="Reset camera view"
          class="h-8 w-8 rounded-lg border border-hairline bg-surface-raised text-ink-secondary hover:text-ink inline-flex items-center justify-center transition-colors">
          <RotateCcw :size="14" :stroke-width="1.5" />
        </button>

        <button
          v-if="webglSupported"
          @click="toggleFullscreen"
          :title="isFullscreen ? 'Exit full screen' : 'Full screen'"
          :class="isFullscreen
            ? 'border-sage/50 bg-sage-muted text-sage'
            : 'border-hairline bg-surface-raised text-ink-secondary hover:text-ink'"
          class="h-8 w-8 rounded-lg border inline-flex items-center justify-center transition-colors">
          <Minimize2 v-if="isFullscreen" :size="14" :stroke-width="1.5" />
          <Maximize2 v-else :size="14" :stroke-width="1.5" />
        </button>
      </div>
    </div>

    <!-- Fallback if WebGL unavailable -->
    <div v-if="!webglSupported" class="p-6">
      <div class="p-3 rounded-lg bg-amber-muted border border-amber/30 text-amber text-xs flex items-center gap-2">
        <AlertTriangle :size="15" :stroke-width="1.5" />
        <span>WebGL is unavailable on this device. Use the Topology tab instead.</span>
      </div>
    </div>

    <!-- Three.js Virtual City Canvas -->
    <div v-else :class="isFullscreen ? 'flex-1 min-h-0' : ''" class="relative overflow-hidden">
      <div
        ref="containerRef"
        :class="isFullscreen ? 'h-full w-full' : 'w-full h-[460px] sm:h-[540px]'"
        class="cursor-grab active:cursor-grabbing"></div>

      <!-- Projected in-world floating labels for bins -->
      <button
        v-for="tag in projectedBinTags"
        :key="tag.id"
        type="button"
        @click="focusOnBin(tag.bin)"
        class="absolute -translate-x-1/2 -translate-y-full px-1.5 py-0.5 rounded bg-surface/92 border text-[10px] font-mono-tabular shadow-sm whitespace-nowrap cursor-pointer"
        :style="{ left: `${tag.x}px`, top: `${tag.y}px`, borderColor: tag.color, color: tag.color }">
        {{ tag.label }}
      </button>

      <!-- Projected in-world floating labels for crew trucks -->
      <div
        v-for="ct in projectedCrewTags"
        :key="ct.id"
        class="absolute -translate-x-1/2 -translate-y-full px-1.5 py-0.5 rounded-full bg-surface/92 border border-slate-blue/50 text-[9px] font-mono-tabular text-ink pointer-events-none whitespace-nowrap"
        :style="{ left: `${ct.x}px`, top: `${ct.y}px` }">
        {{ ct.label }}
      </div>

      <!-- Before / After verification flash card on completion -->
      <div
        v-if="verificationCard"
        class="absolute bottom-5 left-1/2 -translate-x-1/2 bg-surface/95 border border-sage/50 rounded-xl px-4 py-3 shadow-2xl backdrop-blur-md flex items-center gap-3">
        <CheckCircle2 :size="18" :stroke-width="1.75" class="text-sage shrink-0" />
        <div class="text-xs">
          <div class="font-medium text-ink">{{ verificationCard.binName }} · Verified</div>
          <div class="font-mono-tabular text-ink-secondary mt-0.5">
            Before: <span class="text-danger">{{ verificationCard.before }}%</span>
            → After: <span class="text-sage">{{ verificationCard.after }}%</span>
            · <span class="text-amber">+10 Green Points</span>
          </div>
        </div>
      </div>

      <!-- KPI counters -->
      <div class="hidden sm:flex absolute top-3 right-3 gap-2 pointer-events-none">
        <div class="bg-surface/90 border border-hairline-strong rounded-lg px-3 py-1.5 backdrop-blur-md">
          <div class="text-[10px] text-ink-muted">Cleaned</div>
          <div class="text-sm font-mono-tabular font-medium text-sage">{{ cleanedCount }}</div>
        </div>
        <div class="bg-surface/90 border border-hairline-strong rounded-lg px-3 py-1.5 backdrop-blur-md">
          <div class="text-[10px] text-ink-muted">Green Pts</div>
          <div class="text-sm font-mono-tabular font-medium text-amber">+{{ pointsAwarded }}</div>
        </div>
      </div>

      <!-- Legend -->
      <div class="hidden sm:block absolute bottom-3 left-3 bg-surface/90 border border-hairline rounded-lg px-3 py-2 text-[11px] text-ink-secondary space-y-1 backdrop-blur-md pointer-events-none">
        <div class="flex items-center gap-2"><span class="w-2.5 h-2.5 rounded-sm bg-[#2e9e68] inline-block"></span><span>&lt;50% fill</span></div>
        <div class="flex items-center gap-2"><span class="w-2.5 h-2.5 rounded-sm bg-[#d49027] inline-block"></span><span>50–80% fill</span></div>
        <div class="flex items-center gap-2"><span class="w-2.5 h-2.5 rounded-sm bg-[#c94040] inline-block"></span><span>&gt;80% fill (issue)</span></div>
        <div class="flex items-center gap-2 pt-1 border-t border-hairline"><span class="w-2.5 h-2.5 rounded-sm bg-[#f4f6f8] border border-[#2e8b57] inline-block"></span><span>Sanitation truck</span></div>
      </div>

      <!-- Selected Bin Card -->
      <div
        v-if="selectedBin"
        class="absolute top-3 left-3 w-[calc(100%-24px)] max-w-xs bg-surface/95 border border-hairline-strong rounded-xl p-4 shadow-2xl backdrop-blur-md">
        <div class="flex items-start justify-between gap-2 mb-2">
          <div>
            <div class="text-sm font-medium text-ink">{{ selectedBin.binName }}</div>
            <div class="text-[11px] text-ink-muted font-mono-tabular">{{ selectedBin.binId }} · {{ selectedBin.wasteType }}</div>
          </div>
          <button @click="selectedBin = null" class="text-ink-muted hover:text-ink">
            <X :size="16" :stroke-width="1.5" />
          </button>
        </div>

        <div class="grid grid-cols-2 gap-2 my-3 text-xs">
          <div class="bg-surface-deep border border-hairline rounded-lg p-2">
            <div class="text-[10px] text-ink-muted">Fill level</div>
            <div class="text-sm font-mono-tabular font-medium mt-0.5" :style="{ color: statusCss(selectedBin.displayFill) }">
              {{ selectedBin.displayFill }}%
            </div>
          </div>
          <div class="bg-surface-deep border border-hairline rounded-lg p-2">
            <div class="text-[10px] text-ink-muted">Forecast</div>
            <div class="text-xs font-mono-tabular text-ink mt-0.5">{{ selectedBin.predictionLabel }}</div>
          </div>
        </div>

        <div class="flex gap-2">
          <select
            v-model="selectedWorker"
            class="flex-1 h-8 bg-surface-deep border border-hairline text-ink text-xs rounded-lg px-2 focus:outline-none focus:border-sage">
            <option value="">Select worker...</option>
            <option v-for="w in workers" :key="w.id" :value="w.username">{{ w.username }}</option>
          </select>
          <button
            @click="assignFromCard"
            :disabled="!selectedWorker"
            class="h-8 px-3 rounded-lg bg-[#164B35] hover:bg-[#113C2A] disabled:opacity-40 text-white text-xs font-medium inline-flex items-center gap-1 whitespace-nowrap transition-colors">
            <Navigation :size="12" :stroke-width="1.5" />
            <span>Assign</span>
          </button>
        </div>
      </div>
    </div>
  </section>
</template>
