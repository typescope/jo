<script setup>
import { withBase } from 'vitepress'
import { data as integrations } from './integrations.data.js'
</script>

<template>
  <div class="integration-grid">
    <a v-for="card in integrations" :key="card.link" class="integration-card" :href="withBase(card.link)">
      <div class="integration-head">
        <span class="integration-tag">{{ card.tag }}</span>
      </div>
      <h3>{{ card.name }}</h3>
      <p>{{ card.summary }}</p>
      <div class="integration-code" v-html="card.html" />
      <span class="integration-link">Read the guide <span class="vpi-arrow-right" aria-hidden="true"></span></span>
    </a>
  </div>
</template>
