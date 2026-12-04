import { createHighlighter } from './highlight.js'

// The framework cards on the home page. Each snippet is the few lines that
// wire Jo into the framework, taken from its guide.
const integrations = [
  {
    name: 'LangChain',
    tag: 'Python',
    link: '/integration/langchain',
    summary: 'Give a LangChain agent one tool that compiles and runs Jo programs.',
    lang: 'python',
    code: `@tool
def run_jo_program(code: str) -> str:
    return run_jo(code, user_id)
agent = create_agent(
    model, tools=[run_jo_program])`,
  },
  {
    name: 'OpenAI Agents SDK',
    tag: 'Python',
    link: '/integration/openai-agents-sdk',
    summary: 'Expose Jo as a function tool to an OpenAI agent.',
    lang: 'python',
    code: `@function_tool
def run_jo_program(code: str) -> str:
    return run_jo(code, user_id)
agent = Agent(name="Analyst",
    tools=[run_jo_program])`,
  },
  {
    name: 'Harpe',
    tag: 'Jo native',
    link: '/integration/harpe',
    summary: 'Build the whole agent in Jo with a framework sandboxed at compile time.',
    lang: 'jo',
    code: `val runCode = RunCodeTool(sandboxDir)
val tools = runCode.toolset(guestEnv)`,
  },
]

export default {
  async load() {
    const highlight = await createHighlighter()

    return integrations.map(({ lang, code, ...card }) => ({
      ...card,
      html: highlight(lang, code),
    }))
  },
}
