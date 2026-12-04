<script setup>
import { data as jips } from '../../jips/jips.data.js'

function statusClass(status) {
  return `status-${String(status).toLowerCase().replace(/[^a-z0-9]+/g, '-')}`
}

function formatDate(date) {
  return new Date(date).toLocaleDateString('en-US', {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
    timeZone: 'UTC',
  })
}
</script>

<template>
  <div class="article-column">
    <header class="index-header">
      <h1>Jo Improvement Proposals</h1>
      <p>Design proposals for significant changes to the Jo language and toolchain.</p>
      <blockquote class="jip-quote">
        <p>
          There is no royal road to logic, and really valuable ideas can only be
          had at the price of close attention.
        </p>
        <footer>C. S. Peirce, <cite>How to Make Our Ideas Clear</cite></footer>
      </blockquote>
    </header>

    <ol class="entry-list">
      <li v-for="jip in jips" :key="jip.url">
        <a :href="jip.url" class="entry jip-entry">
          <span class="entry-aside">JIP {{ jip.number }}</span>
          <span class="entry-body">
            <span class="entry-title">{{ jip.frontmatter.title }}</span>
            <span v-if="jip.summary" class="entry-summary">{{ jip.summary }}</span>
          </span>
          <time class="jip-created" :datetime="jip.frontmatter.created">
            {{ formatDate(jip.frontmatter.created) }}
          </time>
          <span class="jo-status" :class="statusClass(jip.frontmatter.status)">
            {{ jip.frontmatter.status }}
          </span>
        </a>
      </li>
    </ol>
  </div>
</template>

<style scoped>
.jip-quote {
  margin: 28px 0 0;
  border: 0;
  padding: 0;
  max-width: 34em;
}

.jip-quote p {
  margin: 0;
  color: var(--vp-c-text-2);
  font-size: 0.9375rem;
  font-style: italic;
  line-height: 1.6;
}

.jip-quote footer {
  margin-top: 6px;
  color: var(--vp-c-text-2);
  font-size: 0.8125rem;
}

.jip-entry {
  grid-template-columns: 128px minmax(0, 5fr) minmax(0, 6fr) 112px 88px;
  padding: 18px 0;
}

.jip-entry .entry-title {
  font-size: 1.0625rem;
}

/* Title and summary side by side, as on the blog, where there is room. */
.jip-entry .entry-body {
  display: contents;
}

.jip-entry .entry-summary {
  margin-top: 0;
}

@media (max-width: 1151px) {
  .jip-entry {
    grid-template-columns: 88px minmax(0, 1fr) 112px 88px;
  }

  .jip-entry .entry-body {
    display: block;
  }

  .jip-entry .entry-summary {
    margin-top: 4px;
  }
}

.jip-entry .jip-created {
  grid-column: -3;
}

.jip-entry .jo-status {
  grid-column: -2;
}

.jip-created {
  color: var(--vp-c-text-2);
  font-size: 0.875rem;
  font-variant-numeric: tabular-nums;
  line-height: 1.6;
}

/* On a phone the number and status share the first line and the title takes
   the second. The date is on the proposal's own page. */
@media (max-width: 639px) {
  .jip-entry {
    grid-template-columns: minmax(0, 1fr) auto;
    row-gap: 2px;
  }

  .jip-entry .entry-body {
    grid-row: 2;
    grid-column: 1 / -1;
  }

  .jip-created {
    display: none;
  }
}
</style>
