<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'

// A figure that scrolls sideways when it is wider than the screen. While part
// of it is off-screen to the right, the right edge fades out as a hint.
const scroller = ref(null)
const more = ref(false)
let observer

function update() {
  const el = scroller.value
  if (!el) return

  more.value = el.scrollLeft + el.clientWidth < el.scrollWidth - 1
}

onMounted(() => {
  update()
  observer = new ResizeObserver(update)
  observer.observe(scroller.value)
})

onBeforeUnmount(() => observer?.disconnect())
</script>

<template>
  <div class="integrations-figure" :class="{ more }">
    <div ref="scroller" class="integrations-figure-scroll" @scroll.passive="update">
      <slot />
    </div>
  </div>
</template>
