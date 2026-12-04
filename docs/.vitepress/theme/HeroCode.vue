<script setup>
import { computed, ref } from 'vue'
import { data as snippets } from './hero.data.js'

const current = ref(0)
const tabs = ref([])

function select(i) {
  current.value = (i + snippets.length) % snippets.length
  tabs.value[current.value]?.focus()
}

function onKeydown(event) {
  if (event.key === 'ArrowRight') select(current.value + 1)
  else if (event.key === 'ArrowLeft') select(current.value - 1)
  else if (event.key === 'Home') select(0)
  else if (event.key === 'End') select(snippets.length - 1)
  else return

  event.preventDefault()
}

// The compiler's text is shown as it is printed. It is only split so that the
// gutter bar and the carets can take the colour of the error they belong to.
const diagnosticLines = computed(() =>
  (snippets[current.value].diagnostic?.body ?? '').split('\n').map(line => {
    const [, gutter, rest] = line.match(/^(\|?)(.*)$/)

    return { gutter, rest, mark: /^\s*\^+\s*$/.test(rest) }
  })
)
</script>

<template>
  <div class="hero-code">
    <div class="hero-code-tabs" role="tablist" aria-label="Jo examples" @keydown="onKeydown">
      <button
        v-for="(snippet, i) in snippets"
        :key="snippet.filename"
        :id="`hero-code-tab-${i}`"
        :ref="el => { tabs[i] = el }"
        :class="['tab', { active: i === current }]"
        type="button"
        role="tab"
        aria-controls="hero-code-panel"
        :aria-selected="i === current"
        :tabindex="i === current ? 0 : -1"
        @click="current = i"
      >{{ snippet.filename }}</button>
    </div>

    <!-- The panel is the one scroll container, so it is also the one tab stop
         from which the keyboard can reach code wider than the panel. -->
    <div
      id="hero-code-panel"
      class="hero-code-body"
      role="tabpanel"
      tabindex="0"
      :aria-labelledby="`hero-code-tab-${current}`"
    >
      <div class="hero-code-content">
        <div class="source" v-html="snippets[current].html" />

        <pre v-if="snippets[current].diagnostic" class="diagnostic"><span class="head">{{ snippets[current].diagnostic.head }}</span>
<template v-for="(line, i) in diagnosticLines" :key="i"><span class="mark">{{ line.gutter }}</span><span :class="{ mark: line.mark }">{{ line.rest }}</span>{{ i < diagnosticLines.length - 1 ? '\n' : '' }}</template></pre>
      </div>
    </div>
  </div>
</template>

<style scoped>
.hero-code {
  width: min(500px, 100%);
  overflow: hidden;
  border: 1px solid var(--vp-c-divider);
  border-radius: var(--jo-radius-lg);
  background: var(--vp-code-block-bg);
  font-family: var(--vp-font-family-mono);
  font-size: 13px;
  line-height: 1.65;
  text-align: left;
}

.hero-code-tabs {
  display: flex;
  overflow-x: auto;
  border-bottom: 1px solid var(--vp-c-divider);
  scrollbar-width: none;
}

.tab {
  flex: none;
  margin-bottom: -1px;
  padding: 9px 14px;
  border-bottom: 2px solid transparent;
  color: var(--vp-c-text-2);
  font-family: inherit;
  font-size: 12px;
  line-height: 1.5;
  transition: color 0.2s;
}

/* On a phone the four names share the row evenly, so none is cut off. */
@media (max-width: 479px) {
  .tab {
    flex: 1 1 auto;
    padding: 9px 4px;
    font-size: 11.5px;
  }
}

.tab:hover {
  color: var(--vp-c-text-1);
}

.tab.active {
  border-bottom-color: var(--vp-c-brand-1);
  color: var(--vp-c-text-1);
}

.tab:focus-visible,
.hero-code-body:focus-visible {
  outline: 2px solid var(--vp-c-brand-1);
  outline-offset: -2px;
}

/* The height of the first example with its diagnostic: twelve lines and the
   padding of both blocks. The other examples run to thirteen lines and fit as
   well, so switching tabs never moves the page. */
.hero-code-body {
  height: calc(12 * 1.65em + 55px);
  overflow-x: auto;
  overflow-y: hidden;
}

/* Grows with the widest line, so the diagnostic tint spans the scroll width. */
.hero-code-content {
  display: flex;
  flex-direction: column;
  width: max-content;
  min-width: 100%;
  height: 100%;
}

.source {
  flex: 1;
  padding: 14px 18px;
}

.source :deep(pre),
.diagnostic {
  margin: 0;
  background: transparent;
  font: inherit;
  white-space: pre;
}

.source :deep(code) {
  padding: 0;
  background: none;
  color: var(--vp-c-text-1);
  font: inherit;
}

/* Compiler output, set apart from the source it reports on. */
.diagnostic {
  padding: 12px 18px 14px;
  border-top: 1px solid var(--vp-c-divider);
  background: var(--vp-c-danger-soft);
  color: var(--vp-c-text-1);
}

.diagnostic .head {
  font-weight: 600;
}

.diagnostic .head,
.diagnostic .mark {
  color: var(--jo-rejected);
}
</style>
