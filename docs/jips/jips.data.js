import { createContentLoader } from 'vitepress'

// The first sentence of a proposal's Summary section, as plain text, for the
// list page.
function summaryOf(src) {
  const section = /^## Summary[ \t]*\n+([\s\S]*?)(?:\n[ \t]*\n|(?![\s\S]))/m.exec(src || '')
  if (!section) return ''

  const text = section[1]
    .replace(/\s+/g, ' ')
    .replace(/\[([^\]]+)\]\([^)]*\)/g, '$1')
    .replace(/[*`]/g, '')
    .trim()
  const sentence = /^.*?[.!?](?=\s|$)/.exec(text)

  // A paragraph that only introduces a list or a listing ends in a colon.
  return (sentence ? sentence[0] : text).replace(/:$/, '.')
}

export default createContentLoader('jips/[0-9][0-9][0-9][0-9]-*.md', {
  includeSrc: true,
  transform(rawData) {
    return rawData
      .map(({ src, ...page }) => ({
        ...page,
        number: page.url.split('/').pop().slice(0, 4),
        summary: summaryOf(src),
      }))
      .sort((a, b) => a.number.localeCompare(b.number))
  }
})
