<template>
  <div class="m-navbar">
    <button v-if="back" class="m-navbar-back" type="button" @click="onBack">
      <el-icon :size="18"><ArrowLeft /></el-icon>
    </button>
    <div class="m-navbar-title">{{ title }}</div>
    <slot name="right" />
  </div>
</template>

<script setup>
import { useRouter } from 'vue-router'
import { ArrowLeft } from '@element-plus/icons-vue'

/** 指定返回地址时直接跳转，避免回到上一步未完成的表单。 */
const props = defineProps({
  title: { type: String, default: '' },
  back: { type: Boolean, default: true },
  to: { type: [String, Object], default: '' }
})

const emit = defineEmits(['back'])
const router = useRouter()

function onBack() {
  emit('back')
  if (props.to) {
    router.replace(props.to)
  } else if (window.history.length > 1) {
    router.back()
  } else {
    router.replace('/m/home')
  }
}
</script>
