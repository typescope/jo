import { createMarkdownRenderer } from 'vitepress'

// Code on the home page goes through the renderer that highlights every
// fenced block in the docs, so the home page and the pages agree.
export async function createHighlighter() {
  const config = globalThis.VITEPRESS_CONFIG
  const md = await createMarkdownRenderer(config.srcDir, config.markdown, config.site.base, config.logger)

  // Keep only the highlighted <pre>. The wrapper carries a copy button and a
  // language label that the home page does not use. The tab stop is dropped
  // because the component that shows the code decides what is focusable.
  return (lang, code) =>
    md.render('```' + lang + '\n' + code + '\n```')
      .match(/<pre[\s\S]*<\/pre>/)[0]
      .replace(/^<pre([^>]*?) tabindex="0"/, '<pre$1')
}
