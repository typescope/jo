<script setup>
import { computed } from 'vue'
import { useData } from 'vitepress'

const { frontmatter } = useData()

const published = computed(() => {
  const date = frontmatter.value.date
  if (!date) return ''

  return new Date(date).toLocaleDateString('en-US', {
    year: 'numeric',
    month: 'long',
    day: 'numeric',
    timeZone: 'UTC',
  })
})

const isoDate = computed(() =>
  frontmatter.value.date ? new Date(frontmatter.value.date).toISOString().slice(0, 10) : ''
)
</script>

<template>
  <p v-if="published || frontmatter.author" class="post-meta">
    <time v-if="published" :datetime="isoDate">{{ published }}</time>
    <span v-if="published && frontmatter.author" aria-hidden="true"> · </span>
    <span v-if="frontmatter.author">{{ frontmatter.author }}</span>
  </p>
</template>

<style scoped>
.post-meta {
  margin: 8px 0 32px;
  color: var(--vp-c-text-2);
  font-size: 0.9rem;
}
</style>
