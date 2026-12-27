<script setup lang="ts">
// 扫码输入框（スキャン）：优先摄像头 BarcodeDetector（getUserMedia 预留接入），
// 不支持/无权限时降级手输棚番或SKU；PDA 扫码枪键盘楔入同样走手输框回车提交。
import { onBeforeUnmount, ref } from 'vue'

const props = withDefaults(defineProps<{
  placeholder?: string
  big?: boolean
}>(), { placeholder: '扫码或手输棚番 / SKU，如 A-03-12-2', big: false })

const emit = defineEmits<{ (e: 'scan', code: string): void }>()
const value = ref('')
const scanning = ref(false)
const scanError = ref('')
const videoRef = ref<HTMLVideoElement | null>(null)
let stream: MediaStream | null = null
let rafId = 0

function submit() {
  const code = value.value.trim()
  if (!code) return
  emit('scan', code)
  value.value = ''
}

function stopCamera() {
  scanning.value = false
  cancelAnimationFrame(rafId)
  stream?.getTracks().forEach((t) => t.stop())
  stream = null
}

// 摄像头扫码：BarcodeDetector 为实验性 API，类型用 any 兜底；不可用则提示手输。
async function startCamera() {
  scanError.value = ''
  const Detector = (window as unknown as { BarcodeDetector?: new (o?: object) => { detect: (s: CanvasImageSource) => Promise<Array<{ rawValue: string }>> } }).BarcodeDetector
  if (!navigator.mediaDevices?.getUserMedia || !Detector) {
    scanError.value = '本机浏览器不支持摄像头扫码（BarcodeDetector），请手输或用扫码枪'
    return
  }
  try {
    stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } })
    scanning.value = true
    await new Promise((r) => setTimeout(r, 50))
    if (videoRef.value) {
      videoRef.value.srcObject = stream
      await videoRef.value.play()
    }
    const detector = new Detector({ formats: ['qr_code', 'code_128', 'ean_13'] })
    const tick = async () => {
      if (!scanning.value || !videoRef.value) return
      try {
        const codes = await detector.detect(videoRef.value)
        if (codes.length) {
          emit('scan', codes[0].rawValue)
          stopCamera()
          return
        }
      } catch { /* 单帧识别失败继续下一帧 */ }
      rafId = requestAnimationFrame(tick)
    }
    tick()
  } catch {
    scanError.value = '摄像头权限被拒绝或不可用，请手输棚番/SKU'
    stopCamera()
  }
}

onBeforeUnmount(stopCamera)
</script>

<template>
  <div class="scan-box" :class="{ big: props.big }">
    <div class="scan-row">
      <input
        v-model="value" :placeholder="props.placeholder" autocomplete="off"
        @keyup.enter="submit"
      />
      <button type="button" class="btn primary" @click="submit">确认扫码</button>
      <button type="button" class="btn" @click="scanning ? stopCamera() : startCamera()">
        {{ scanning ? '关闭摄像头' : '摄像头扫码' }}
      </button>
    </div>
    <video v-if="scanning" ref="videoRef" class="scan-video" playsinline muted />
    <p v-if="scanError" class="hint warn">{{ scanError }}</p>
  </div>
</template>
