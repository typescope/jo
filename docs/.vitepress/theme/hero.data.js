import { createHighlighter } from './highlight.js'

// The home page examples, highlighted at build time.
//
// Each one is a program the compiler accepts as a file, apart from main.jo,
// whose last line is the error on show. Check a change with bin/type. The
// panel fits 13 lines of about 55 columns, and main.jo shares that height
// with its diagnostic.
const snippets = [
  {
    filename: 'main.jo',
    code: `// Code an agent wrote. The compiler infers what it uses.
def greet() = println "hello"   // inferred: stdout
def work() = greet()            // inferred: stdout

// The host decides what that code is allowed to use.
def main =
  allow IO.stdout in work()     // ok: stdout is granted
  allow none in work()          // error`,
    // Verbatim compiler output for the program above, minus the trace.
    diagnostic: {
      head: 'Error at main.jo:8:17',
      body: `|   allow none in work()          // error
|                 ^^^^^^
|                 Parameter not allowed: stdout`,
    },
  },
  {
    // Complete once the rest of the library in tests/pos/html-dsl.jo is in
    // scope: el, Node, HtmlArg and the other tags, each defined like div.
    filename: 'html-dsl.jo',
    code: `// A DSL from ordinary functions. Each tag is a vararg
// function and := is a user-defined operator.
def div(args: ..HtmlArg): Node = el("div", ..args)
def (attr: String) := (value: String) = attr ~ value

def page =
  html:
    "lang" := "en"
    body:
      div:
        "id" := "app"
        h1: "Pixel Bloom"
        span: "class" := "pixel p1"`,
  },
  {
    filename: 'config.jo',
    code: `class Db(host: String, port: Int)
class Server(host: String, routes: List[String], db: Db)

// Configuration in plain Jo, checked by the compiler:
// named arguments, one per line
def config =
  Server:
    host = "0.0.0.0"
    routes = ["/api/users", "/api/orders", "/health"]
    db = Db:
      host = "db.local"
      port = 5432`,
  },
  {
    filename: 'patterns.jo',
    code: `// A named, reusable pattern
pattern Positive: Partial[Int] = case x if x > 0

def split(list: List[Int]) =
  match list
    case [..positives while Positive, ..rest] =>
      println "pos = \\{positives}, rest = \\{rest}"

// A regex pattern binds its named groups as variables
def extract(msg: String) =
  if msg is \`(?s)<code>(?<prog>.*)</code>\` then
    println prog`,
  },
]

export default {
  async load() {
    const highlight = await createHighlighter()

    return snippets.map(({ filename, code, diagnostic }) => ({
      filename,
      diagnostic,
      html: highlight('jo', code),
    }))
  },
}
