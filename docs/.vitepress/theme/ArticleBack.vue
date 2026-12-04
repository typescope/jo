<script setup>
import { computed } from 'vue'
import { useData, withBase } from 'vitepress'

// Blog posts and proposals have no sidebar to show where they belong, so each
// one names its list above the title.
const { page } = useData()

// At the foot of an entry the same link is spelled out, since nothing else
// follows the text.
defineProps({ foot: Boolean })

const parent = computed(() => {
  const path = page.value.relativePath
  if (path.startsWith('blog/') && path !== 'blog/index.md') return { text: 'Blog', link: '/blog/', all: 'All posts' }
  if (path.startsWith('jips/') && path !== 'jips/index.md') return { text: 'JIPs', link: '/jips/', all: 'All proposals' }
  return null
})
</script>

<template>
  <p v-if="parent && foot" class="article-foot">
    <a :href="withBase(parent.link)">
      <span class="vpi-arrow-left" aria-hidden="true"></span>{{ parent.all }}
    </a>
  </p>
  <a v-else-if="parent" class="article-back" :href="withBase(parent.link)">
    <span class="vpi-arrow-left" aria-hidden="true"></span>{{ parent.text }}
  </a>
</template>
