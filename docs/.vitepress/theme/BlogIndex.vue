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

function isoDate(date) {
  return new Date(date).toISOString().slice(0, 10)
}
</script>

<template>
  <div class="article-column">
    <header class="index-header">
      <h1>Blog</h1>
      <p>Release notes and longer articles about the Jo programming language.</p>
    </header>

    <ol class="entry-list">
      <li v-for="post in posts" :key="post.url">
        <a :href="post.url" class="entry post-entry">
          <time class="entry-aside" :datetime="isoDate(post.frontmatter.date)">
            {{ formatDate(post.frontmatter.date) }}
          </time>
          <span class="entry-body">
            <span class="entry-title">{{ post.frontmatter.title }}</span>
            <span v-if="post.frontmatter.description" class="entry-summary">
              {{ post.frontmatter.description }}
            </span>
          </span>
        </a>
      </li>
    </ol>

    <p v-if="posts.length === 0" class="entry-empty">No posts yet.</p>
  </div>
</template>

<style scoped>
/* Date, title and summary side by side where there is room for three
   columns, then the summary under the title, then everything stacked. */
.post-entry {
  grid-template-columns: 128px minmax(0, 5fr) minmax(0, 6fr);
}

.post-entry .entry-body {
  display: contents;
}

.post-entry .entry-summary {
  margin-top: 0;
}

@media (max-width: 959px) {
  .post-entry {
    grid-template-columns: 112px minmax(0, 1fr);
  }

  .post-entry .entry-body {
    display: block;
  }

  .post-entry .entry-summary {
    margin-top: 4px;
  }
}

@media (max-width: 639px) {
  .post-entry {
    grid-template-columns: minmax(0, 1fr);
    row-gap: 4px;
  }
}
</style>
