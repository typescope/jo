import { defineConfig } from 'vitepress'
import { readFileSync } from 'fs'
import { resolve, dirname } from 'path'
import { fileURLToPath } from 'url'
import githubLight from 'shiki/themes/github-light.mjs'
import githubDark from 'shiki/themes/github-dark.mjs'

const __dirname = dirname(fileURLToPath(import.meta.url))

// Syntax colours. Green, amber and red mean granted, confined and rejected on
// this site, and blue is a link, so ordinary tokens stay on the hues those
// four leave free. Roles are told apart by hue and weight:
//
//   keyword     violet, hue 300
//   type        teal, hue 205
//   literal     plum, hue 350
//   definition  ink, bold
//   comment     the page's own grey
//
// Operators and plain names are ink. The three hues share one lightness, 46
// in light mode and 80 in dark, as the colours in custom.css do. Every one
// is at least 4.5:1 on the code background.
const syntax = {
  light: {
    ink: '#221d17',
    keyword: '#6b30af',
    type: '#02646d',
    string: '#8e2f63',
    constant: '#8e2f63',
    comment: '#6f685c',
    added: '#21763c',
    removed: '#9c443c',
  },
  dark: {
    ink: '#ebe7e2',
    keyword: '#c8aefa',
    type: '#71cfd9',
    string: '#eba6c6',
    constant: '#eba6c6',
    comment: '#908b84',
    added: '#83d494',
    removed: '#ffa196',
  },
}

// GitHub's themes supply the scope rules. Their colours are swapped for the
// roles above, and a few rules are added where GitHub gives two roles one
// colour: a definition and a type, an operator and a keyword.
function codeThemeFrom(base, name, from, c) {
  return {
    ...base,
    name,
    colorReplacements: {
      [from.ink]: c.ink,
      [from.keyword]: c.keyword,
      [from.entity]: c.type,
      [from.string]: c.string,
      ...(from.regexp ? { [from.regexp]: c.string } : {}),
      [from.constant]: c.constant,
      [from.comment]: c.comment,
      // Parameters and other variables. Orange would read as "confined".
      [from.variable]: c.ink,
      // What is left of GitHub's green and red after the rules below is diff
      // output, where they do mean added and removed.
      [from.green]: c.added,
      [from.red]: c.removed,
    },
    tokenColors: [
      ...base.tokenColors,
      // A shell command name is scoped as a function call with a nested
      // entity, so it is named here to take the whole style, not half of it.
      { scope: ['entity.name.function', 'entity.name.command', 'support.function.builtin.shell'], settings: { foreground: c.ink, fontStyle: 'bold' } },
      { scope: ['keyword.operator', 'punctuation.definition.list.begin.markdown'], settings: { foreground: c.ink } },
      // In a shell command only quoted strings and comments are coloured.
      // Flags and bare arguments are ink, so a command line reads as text.
      { scope: ['string.unquoted.argument.shell', 'constant.other.option'], settings: { foreground: c.ink } },
      // Operators that are words still read as keywords.
      {
        scope: ['keyword.operator.logical.python', 'keyword.operator.word', 'keyword.operator.new', 'keyword.operator.expression', 'entity.name.tag'],
        settings: { foreground: c.keyword },
      },
      { scope: ['constant.character.escape', 'string.regexp constant.character.escape'], settings: { foreground: c.constant, fontStyle: 'bold' } },
    ],
  }
}

const codeTheme = {
  light: codeThemeFrom(githubLight, 'jo-light', {
    ink: '#24292e', keyword: '#d73a49', entity: '#6f42c1', string: '#032f62', constant: '#005cc5',
    comment: '#6a737d', variable: '#e36209', green: '#22863a', red: '#b31d28',
  }, syntax.light),
  dark: codeThemeFrom(githubDark, 'jo-dark', {
    ink: '#e1e4e8', keyword: '#f97583', entity: '#b392f0', string: '#9ecbff', constant: '#79b8ff',
    comment: '#6a737d', variable: '#ffab70', green: '#85e89d', red: '#fdaeb7', regexp: '#dbedff',
  }, syntax.dark),
}

// A comment that reports the compiler's verdict on its line takes the colour
// of that verdict. The transformer only adds a class, so custom.css can give
// it the right shade in light and dark.
const verdicts = [
  ['jo-verdict-rejected', /^(?:\/\/|#)\s*(?:[❌✗]|(?:error|invalid|rejected)\s*(?:$|[:,.!(—–-]))/i],
  ['jo-verdict-granted', /^(?:\/\/|#)\s*(?:[✓✅]|(?:ok|valid)\s*(?:$|[:,.!(—–-]))/i],
  ['jo-verdict-caution', /^(?:\/\/|#)\s*warning\s*(?:$|[:,.!(—–-])/i],
]

const verdictComments = {
  name: 'jo:verdict-comments',
  span(node) {
    const text = node.children.map(child => child.value ?? '').join('').trim()
    const verdict = verdicts.find(([, pattern]) => pattern.test(text))

    if (verdict) this.addClassToHast(node, verdict[0])
  },
}

// The grammar notation of the syntax summary and the proposals: a rule name,
// quoted terminals, `(* ... *)` comments and `-- label` notes.
const ebnfGrammar = {
  name: 'ebnf',
  scopeName: 'source.ebnf',
  patterns: [
    { name: 'comment.block.ebnf', begin: '\\(\\*', end: '\\*\\)' },
    { name: 'comment.line.ebnf', match: '--\\s.*$' },
    { name: 'string.quoted.double.ebnf', begin: '"', end: '"', patterns: [{ match: '\\\\.' }] },
    { name: 'string.quoted.single.ebnf', begin: "'", end: "'" },
    { name: 'entity.name.function.ebnf', match: '^\\s*[A-Za-z_][A-Za-z0-9_]*(?=\\s*(?:::)?=)' },
    { name: 'constant.language.ebnf', match: '\\b[A-Z][A-Z0-9_]+\\b' },
  ],
}

const joGrammar = JSON.parse(readFileSync(resolve(__dirname, '../../tools/vscode/syntaxes/jo.tmLanguage.json'), 'utf-8'))

// Written by .github/scripts/fetch-stdlib-docs.sh, newest version first. Absent
// on a local build and until a release ships a docs asset, in which case the
// Standard Library entry is left out rather than linking somewhere that 404s.
const stdlibVersions = (() => {
  try {
    return JSON.parse(readFileSync(resolve(__dirname, '../public/stdlib/versions.json'), 'utf-8'))
  } catch {
    return []
  }
})()

// Only the newest version is linked — a list of every release would not scale.
// Older bundles stay published and reachable at /stdlib/<version>/.
const stdlibNav = stdlibVersions.length === 0 ? [] : [{
  text: 'Standard Library',
  // Not a VitePress page, so open it directly instead of via the SPA router.
  link: `/stdlib/${stdlibVersions[0]}/`,
  target: '_blank',
}]

export default defineConfig({
  title: 'Jo Programming Language',
  description: 'Jo is a statically typed language with compile-time sandboxing. Capabilities are explicit, fine-grained, and checked by the compiler.',
  srcDir: '.',
  srcExclude: ['**/.vitepress/**', '**/img/**', '**/jo_lexer.py*', '**/setup.py', '**/__pycache__/**'],

  head: [
    ['link', { rel: 'icon', type: 'image/svg+xml', href: '/img/logo.svg' }],
    // iOS home screen does not render SVG icons, so ship a raster fallback.
    ['link', { rel: 'apple-touch-icon', sizes: '180x180', href: '/apple-touch-icon.png' }],
    ['meta', { property: 'og:site_name', content: 'Jo' }],
    ['meta', { property: 'og:image', content: 'https://jo-lang.org/apple-touch-icon.png' }],
    ['meta', { name: 'twitter:card', content: 'summary' }],
  ],

  // The blog index is a component on an untitled page. Name it here, so the
  // tab and its link preview do not fall back to the site title alone.
  transformPageData(pageData) {
    if (pageData.relativePath === 'blog/index.md' && !pageData.frontmatter.title) {
      pageData.title = 'Blog'
      pageData.description = 'Release notes and longer articles about the Jo programming language.'
    }

    // A post or a proposal is a dated record with an author, not a page of
    // documentation for readers to correct, so it has no edit link.
    if (/^(blog|jips)\//.test(pageData.relativePath)) {
      pageData.frontmatter.editLink = false
    }
  },

  // Link previews: each page announces its own title, summary and address.
  // The address is the one the site serves. Without cleanUrls that is a
  // directory for an index page and a .html file for every other page.
  transformHead({ pageData, title, description }) {
    if (pageData.isNotFound) return []

    const path = pageData.relativePath.replace(/(^|\/)index\.md$/, '$1').replace(/\.md$/, '.html')
    const isPost = /^blog\/.+/.test(path)

    return [
      ['meta', { property: 'og:type', content: isPost ? 'article' : 'website' }],
      ['meta', { property: 'og:title', content: title }],
      ['meta', { property: 'og:description', content: description }],
      ['meta', { property: 'og:url', content: `https://jo-lang.org/${path}` }],
    ]
  },

  vite: {
    resolve: { preserveSymlinks: true }
  },

  markdown: {
    theme: codeTheme,
    codeTransformers: [verdictComments],

    // Sentence case, to match custom titles written in the pages.
    container: {
      infoLabel: 'Info',
      tipLabel: 'Tip',
      warningLabel: 'Warning',
      dangerLabel: 'Danger',
      detailsLabel: 'Details',
    },

    languages: [
      {
        ...joGrammar,
        name: 'jo',
      },
      ebnfGrammar,
    ]
  },

  themeConfig: {
    siteTitle: 'Language',
    logo: { light: '/img/logo.svg', dark: '/img/logo-dark.svg', alt: 'Jo' },

    notFound: {
      title: 'Page not found',
      quote: 'The address may be mistyped, or the page may have moved. Search finds a page by its name.',
      linkText: 'Go to the home page',
    },

    // Shown on pages without a sidebar: home, blog and JIPs.
    footer: {
      message: 'Jo is developed and maintained by <a href="https://typescope.ai">TypeScope</a>.',
      copyright: 'Released under the <a href="https://github.com/typescope/jo/blob/main/LICENSE">Apache License 2.0</a>.',
    },

    // activeMatch keeps a section marked on every page inside it, not only on
    // the page its link points to. Overview covers the folders that share the
    // root sidebar.
    nav: [
      { text: 'Overview', link: '/overview/', activeMatch: '^/(overview|security|integration|guides)/' },
      { text: 'Build Tool', link: '/usage/install', activeMatch: '^/usage/' },
      { text: 'Language Reference', link: '/language/design-principles', activeMatch: '^/language/' },
      ...stdlibNav,
      { text: 'JIPs', link: '/jips/', activeMatch: '^/jips/' },
      { text: 'Blog', link: '/blog/', activeMatch: '^/blog/' },
    ],

    sidebar: {
      '/': [
        {
          text: 'Overview',
          items: [
            { text: 'Introduction', link: '/overview/' },
            { text: 'Language Tour', link: '/overview/language-tour' },
            { text: 'Compile-Time Sandboxing', link: '/overview/capabilities' },
            { text: 'Cheat Sheet', link: '/overview/cheat-sheet' },
          ]
        },
        {
          text: 'Security',
          items: [
            { text: 'Popular Languages Are Unsafe', link: '/security/security-problem' },
            { text: 'Two-World Architecture', link: '/security/two-worlds' },
            { text: 'Secure Language Design', link: '/security/language-design' },
            { text: 'Data Query Agent', link: '/security/examples/data-query-agent' },
          ]
        },
        {
          text: 'Integration',
          items: [
            { text: 'Overview', link: '/integration/' },
            { text: 'LangChain', link: '/integration/langchain' },
            { text: 'OpenAI Agents SDK', link: '/integration/openai-agents-sdk' },
            { text: 'Harpe', link: '/integration/harpe' },
          ]
        },
        {
          text: 'Language Guides',
          items: [
            { text: 'Algebraic Data Types', link: '/guides/adt' },
            { text: 'Pattern-Oriented Programming', link: '/guides/patterns' },
            { text: 'String Literals', link: '/guides/string' },
            { text: 'Error Handling', link: '/guides/error-model' },
            { text: 'Classes and Views', link: '/guides/interface-views' },
            { text: 'Regular Expressions', link: '/guides/regular-expression' },
            { text: 'Context Parameters', link: '/guides/context-parameters' },
            { text: 'Deferred Functions', link: '/guides/deferred-functions' },
          ]
        },
        {
          text: 'Interoperability',
          items: [
            { text: 'Python', link: '/guides/python-interoperability' },
            { text: 'Ruby', link: '/guides/ruby-interoperability' },
            { text: 'JavaScript', link: '/guides/javascript-interoperability' },
          ]
        }
      ],

      '/usage/': [
        {
          text: 'Getting Started',
          items: [
            { text: 'Install', link: '/usage/install' },
            { text: 'Hello, World!', link: '/usage/getting-started' },
            { text: 'Editor Support', link: '/usage/ide' },
          ]
        },
        {
          text: 'Concepts',
          items: [
            { text: 'Projects', link: '/usage/concepts/projects' },
            { text: 'Packages', link: '/usage/concepts/packages' },
            { text: 'Pure Packages', link: '/usage/concepts/pure-packages' },
            { text: 'Dependency Depth', link: '/usage/concepts/dependency-depth' },
            { text: 'Lock File', link: '/usage/concepts/lock-file' },
            { text: 'Pinning', link: '/usage/concepts/pinning' },
            { text: 'Pre-Releases', link: '/usage/concepts/prereleases' },
            { text: 'Versioning', link: '/usage/concepts/versioning' },
          ]
        },
        {
          text: 'Guides',
          items: [
            { text: 'Creating a Project', link: '/usage/guides/creating-a-project' },
            { text: 'Managing Dependencies', link: '/usage/guides/dependencies' },
            { text: 'Resources', link: '/usage/guides/resources' },
            { text: 'Testing', link: '/usage/guides/testing' },
            { text: 'Publishing a Package', link: '/usage/guides/publishing' },
            { text: 'Writing FFI Packages', link: '/usage/guides/ffi' },
            { text: 'Memory in Native Programs', link: '/usage/guides/memory' },
          ]
        },
        {
          text: 'Reference',
          items: [
            { text: 'Build Spec', link: '/usage/reference/build-spec' },
            { text: 'Compiler Options', link: '/usage/reference/compiler-options' },
            { text: 'Library Metadata', link: '/usage/reference/library-metadata' },
            { text: 'Dependency Resolution', link: '/usage/reference/dependency-resolution' },
            { text: 'Registry', link: '/usage/reference/registry' },
          ]
        },
        {
          text: 'Commands',
          items: [
            { text: 'Overview', link: '/usage/commands/index' },
            { text: 'jo new', link: '/usage/commands/new' },
            { text: 'jo build', link: '/usage/commands/build' },
            { text: 'jo run', link: '/usage/commands/run' },
            { text: 'jo doc', link: '/usage/commands/doc' },
            { text: 'jo package', link: '/usage/commands/package' },
            { text: 'jo info', link: '/usage/commands/info' },
            { text: 'jo deps', link: '/usage/commands/deps' },
            { text: 'jo lock', link: '/usage/commands/lock' },
            { text: 'jo clean', link: '/usage/commands/clean' },
            { text: 'jo compile', link: '/usage/commands/compile' },
            { text: 'jo versions', link: '/usage/commands/versions' },
            { text: 'jo exec', link: '/usage/commands/exec' },
          ]
        }
      ],

      // No sidebar: a post list of one link only took space from the article.
      '/blog/': [],

      '/jips/': [],

      '/language/': [
        {
          text: 'Foundations',
          items: [
            { text: 'Design Principles', link: '/language/design-principles' },
            { text: 'Name Universes', link: '/language/names' },
            { text: 'Visibility and Coherence', link: '/language/visibility-coherence' },
          ]
        },
        {
          text: 'Syntax',
          items: [
            { text: 'Structure & Convention', link: '/language/syntax/structure-and-convention' },
            { text: 'Expression Syntax', link: '/language/syntax/expression-syntax' },
            { text: 'Block Comments', link: '/language/syntax/block-comment' },
            { text: 'Syntax Summary', link: '/language/syntax/syntax-summary' },
          ]
        },
        {
          text: 'Types',
          items: [
            { text: 'Overview', link: '/language/types/overview' },
            { text: 'Basic Types', link: '/language/types/basic-types' },
            { text: 'Lambda Types', link: '/language/types/lambda-types' },
            { text: 'Named Types', link: '/language/types/named-types' },
            { text: 'Union Types', link: '/language/types/union-types' },
            { text: 'Duck Types', link: '/language/types/duck-types' },
            { text: 'Extension Types', link: '/language/types/extension-types' },
            { text: 'Annotation Types', link: '/language/types/annotation-types' },
            { text: 'Type Inference', link: '/language/types/type-inference' },
            { text: 'Type Adaptation', link: '/language/types/type-adaptation' },
          ]
        },
        {
          text: 'Expressions',
          items: [
            { text: 'Overview', link: '/language/expressions/overview' },
            { text: 'Expression Forms', link: '/language/expressions/expression-forms' },
            { text: 'Applications', link: '/language/expressions/applications' },
            { text: 'Phrases', link: '/language/expressions/phrases' },
            { text: 'Blocks', link: '/language/expressions/blocks' },
            { text: 'Control Flow', link: '/language/expressions/control-flow' },
            { text: 'Rescue Expression', link: '/language/expressions/rescue-expression' },
            { text: 'Lambdas', link: '/language/expressions/lambdas' },
            { text: 'Literals', link: '/language/expressions/literals' },
            { text: 'Is Expression', link: '/language/expressions/is-expression' },
            { text: 'Regular Expressions', link: '/language/expressions/regular-expressions' },
            { text: 'String Literals', link: '/language/expressions/string' },
            { text: 'Dropping Values', link: '/language/expressions/drop-values' },
          ]
        },
        {
          text: 'Patterns',
          items: [
            { text: 'Overview', link: '/language/patterns/overview' },
            { text: 'Pattern Forms', link: '/language/patterns/pattern-forms' },
            { text: 'Regex Patterns', link: '/language/patterns/regex-patterns' },
            { text: 'Sequence Patterns', link: '/language/patterns/sequence-patterns' },
            { text: 'Flow Typing', link: '/language/patterns/flow-typing' },
          ]
        },
        {
          text: 'Definitions',
          items: [
            { text: 'Overview', link: '/language/definitions/overview' },
            { text: 'Function Definitions', link: '/language/definitions/function-definitions' },
            { text: 'Value Definitions', link: '/language/definitions/value-definitions' },
            { text: 'Pattern Value Definitions', link: '/language/definitions/pattern-value-definitions' },
            { text: 'Pattern Definitions', link: '/language/definitions/pattern-definitions' },
            { text: 'Context Parameters', link: '/language/definitions/context-parameters' },
            { text: 'Varargs', link: '/language/definitions/varargs' },
            { text: 'Autos', link: '/language/definitions/autos' },
            { text: 'Deferred Functions', link: '/language/definitions/deferred-functions' },
            { text: 'Section Definitions', link: '/language/definitions/section-definitions' },
            { text: 'Interface Definitions', link: '/language/definitions/interface-definitions' },
            { text: 'Extension Definitions', link: '/language/definitions/extension-definitions' },
            { text: 'Type Definitions', link: '/language/definitions/type-definitions' },
            { text: 'Class Definitions', link: '/language/definitions/class-definitions' },
            { text: 'Object Definitions', link: '/language/definitions/object-definitions' },
            { text: 'Algebraic Data Types', link: '/language/definitions/union-definition' },
            { text: 'Annotations', link: '/language/definitions/annotations' },
          ]
        }
      ]
    },

    socialLinks: [
      { icon: 'github', link: 'https://github.com/typescope/jo' }
    ],

    search: {
      provider: 'local'
    },

    outline: {
      level: [2, 3]
    },

    editLink: {
      pattern: 'https://github.com/typescope/jo/edit/main/docs/:path',
      text: 'Edit this page on GitHub',
    },
  }
})
