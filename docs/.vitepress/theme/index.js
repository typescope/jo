import { h } from 'vue'
import DefaultTheme from 'vitepress/theme'
import HeroCode from './HeroCode.vue'
import ArticleBack from './ArticleBack.vue'
import BlogIndex from './BlogIndex.vue'
import HomePosts from './HomePosts.vue'
import IntegrationCards from './IntegrationCards.vue'
import JipIndex from './JipIndex.vue'
import JipMeta from './JipMeta.vue'
import PostMeta from './PostMeta.vue'
import ScrollFigure from './ScrollFigure.vue'
import './custom.css'

export default {
  extends: DefaultTheme,
  Layout() {
    return h(DefaultTheme.Layout, null, {
      'home-hero-image': () => h(HeroCode),
      'doc-before': () => h(ArticleBack),
      'doc-after': () => h(ArticleBack, { foot: true })
    })
  },
  enhanceApp({ app }) {
    app.component('BlogIndex', BlogIndex)
    app.component('HomePosts', HomePosts)
    app.component('IntegrationCards', IntegrationCards)
    app.component('JipIndex', JipIndex)
    app.component('JipMeta', JipMeta)
    app.component('PostMeta', PostMeta)
    app.component('ScrollFigure', ScrollFigure)
  }
}
