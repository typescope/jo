<script setup>
import { data as posts } from '../../blog/posts.data.js'

// Dates in front matter are calendar days, so format them in UTC to keep the
// day from shifting with the reader's time zone.
function formatDate(date) {
  return new Date(date).toLocaleDateString('en-US', {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
    timeZone: 'UTC',
  })
}

const latest = posts.slice(0, 5)
</script>

<template>
  <ul class="home-posts">
    <li v-for="post in latest" :key="post.url">
      <time :datetime="new Date(post.frontmatter.date).toISOString().slice(0, 10)">
        {{ formatDate(post.frontmatter.date) }}
      </time>
      <a :href="post.url">{{ post.frontmatter.title }}</a>
    </li>
  </ul>
</template>

<style scoped>
.home-posts {
  margin: 28px 0 0;
  padding: 0;
  border-top: 1px solid var(--vp-c-divider);
  list-style: none;
}

.home-posts li {
  display: grid;
  grid-template-columns: 112px 1fr;
  column-gap: 16px;
  align-items: baseline;
  margin: 0;
  padding: 12px 0;
  border-bottom: 1px solid var(--vp-c-divider);
}

.home-posts time {
  color: var(--vp-c-text-2);
  font-size: 14px;
  font-variant-numeric: tabular-nums;
}

.home-posts a {
  color: var(--vp-c-brand-1);
  font-weight: 500;
  text-decoration: underline transparent;
  text-decoration-thickness: 1px;
  text-underline-offset: 3px;
  transition: color 0.2s, text-decoration-color 0.2s;
}

.home-posts a:hover {
  color: var(--vp-c-brand-2);
  text-decoration-color: currentColor;
}

@media (max-width: 640px) {
  .home-posts li {
    grid-template-columns: 1fr;
    row-gap: 2px;
  }
}
</style>
