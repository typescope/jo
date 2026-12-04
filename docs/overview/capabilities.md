# Compile-Time Sandboxing

Jo gives you **compile-time sandboxing**: code can only touch the resources it
is explicitly granted, and the compiler checks it before the program runs.
Unlike a runtime sandbox — a container, VM, or seccomp filter that polices a
running program from the outside — the boundary lives in the program itself.

## What is Compile-Time Sandboxing?

<img src="/img/compile-time-sandboxing.svg" alt="No ambient authority. A confined function can reach the outside world only through the capabilities passed to it as parameters." style="display:block;margin:1.5rem auto;width:100%;height:auto" />

Function parameters (capabilities) are the only door to the outside world.

## Why Compile-Time Sandboxing?

<style>
.sbx-cmp { border: 1px solid var(--vp-c-divider); border-radius: 12px; overflow: hidden; margin: 24px 0; font-size: 14px; line-height: 1.5; }
.sbx-cmp .sbx-head, .sbx-cmp .sbx-row { display: grid; grid-template-columns: 1fr 1fr; }
.sbx-cmp .sbx-cell { padding: 16px 20px; }
.sbx-cmp .sbx-cell:first-child { border-right: 1px solid var(--vp-c-divider); }
.sbx-cmp .sbx-row .sbx-cell { border-top: 1px solid var(--vp-c-divider); }
.sbx-cmp .sbx-ct { background: var(--vp-c-brand-soft); }
.sbx-cmp .sbx-head .sbx-title { font-weight: 700; font-size: 16px; color: var(--vp-c-text-1); display: flex; align-items: center; gap: 8px; }
.sbx-cmp .sbx-head .sbx-ct .sbx-title { color: var(--vp-c-brand-1); }
.sbx-cmp .sbx-sub { font-size: 13px; color: var(--vp-c-text-2); margin-top: 2px; }
.sbx-cmp .sbx-item { font-weight: 600; color: var(--vp-c-text-1); display: flex; align-items: center; gap: 8px; }
.sbx-cmp .sbx-desc { color: var(--vp-c-text-2); margin-top: 4px; padding-left: 26px; }
.sbx-cmp .sbx-ico { flex: none; width: 18px; height: 18px; border-radius: 50%; display: inline-flex; align-items: center; justify-content: center; font-size: 11px; font-weight: 700; }
.sbx-cmp .sbx-no { color: var(--vp-c-red-1); background: var(--vp-c-red-soft); }
.sbx-cmp .sbx-yes { color: var(--vp-c-green-1); background: var(--vp-c-green-soft); }
.sbx-cmp .sbx-badge { font-size: 11px; font-weight: 600; padding: 1px 8px; border-radius: 4px; color: var(--vp-c-brand-1); border: 1px solid var(--vp-c-brand-1); margin-left: auto; }
@media (max-width: 599px) {
  .sbx-cmp .sbx-head, .sbx-cmp .sbx-row { grid-template-columns: 1fr; }
  .sbx-cmp .sbx-cell:first-child { border-right: none; }
  .sbx-cmp .sbx-head .sbx-cell + .sbx-cell { border-top: 1px solid var(--vp-c-divider); }
}
</style>

<div class="sbx-cmp">
  <div class="sbx-head">
    <div class="sbx-cell">
      <div class="sbx-title">Runtime sandboxing</div>
      <div class="sbx-sub">Enforced in the infrastructure, after deployment</div>
    </div>
    <div class="sbx-cell sbx-ct">
      <div class="sbx-title">Compile-time sandboxing <span class="sbx-badge">Jo</span></div>
      <div class="sbx-sub">Enforced by the compiler, before code runs</div>
    </div>
  </div>
  <div class="sbx-row">
    <div class="sbx-cell">
      <div class="sbx-item"><span class="sbx-ico sbx-no">✕</span> Blind to business logic</div>
      <div class="sbx-desc">Can block syscalls and files, but cannot express rules like "read only this user's rows" or "only these 2 narrowed REST APIs"</div>
    </div>
    <div class="sbx-cell sbx-ct">
      <div class="sbx-item"><span class="sbx-ico sbx-yes">✓</span> Aware of business logic</div>
      <div class="sbx-desc">Rules like "read only this user's rows" or "only these 5 narrowed REST APIs" are typed capabilities the compiler enforces.</div>
    </div>
  </div>
  <div class="sbx-row">
    <div class="sbx-cell">
      <div class="sbx-item"><span class="sbx-ico sbx-no">✕</span> Boundary buried in deployment stack</div>
      <div class="sbx-desc">Authority is scattered across configs and runtime parameters — auditing means digging through infrastructure.</div>
    </div>
    <div class="sbx-cell sbx-ct">
      <div class="sbx-item"><span class="sbx-ico sbx-yes">✓</span> Boundary is typed, versioned code</div>
      <div class="sbx-desc">Authority is declared in typed interfaces — auditing means reviewing code in version control.</div>
    </div>
  </div>
  <div class="sbx-row">
    <div class="sbx-cell">
      <div class="sbx-item"><span class="sbx-ico sbx-no">✕</span> Violations surface at runtime</div>
      <div class="sbx-desc">Escapes are discovered at runtime, after the code is already deployed.</div>
    </div>
    <div class="sbx-cell sbx-ct">
      <div class="sbx-item"><span class="sbx-ico sbx-yes">✓</span> Violations are compile errors</div>
      <div class="sbx-desc">The compiler pinpoints them in source, with detailed errors — avoids unnecessary deployment on infrastructure.</div>
    </div>
  </div>
</div>

A runtime sandbox speaks the operating system's language: processes, files, sockets.
The rules worth enforcing need to be written
in the application's language — which rows, which endpoints, which
user's data — and a boundary can only enforce what it can express. Types put
the boundary at the application level.

## How It Works: Capabilities

Under the hood, compile-time sandboxing is built on **capability-based
security**: access to resources and services is controlled by capabilities —
references that must be explicitly provided.

Jo follows the [object-capability model][1], where capabilities are service and
resource references. Reasoning about security becomes simpler if the only way to
perform _dangerous actions_ is via explicitly provided capabilities: **we can
control what a function may do by controlling the references that it receives**,
on the condition that _all side channels are removed_.

Traditional languages instead hand out too many capabilities by default —
global variables, file system and network access, system calls, FFI,
reflection, control flow effects. These are _ambient authorities_: available
without explicit authorization, and the reason confinement is so hard
([Lampson 1973](https://doi.org/10.1145/362375.362389)). They defeat two
fundamental security principles — the **principle of least privilege** (grant
only the minimum needed) and **complete mediation** (verify all access). Jo
removes ambient authority:

- No global variables
- All resource access through explicit parameters
- Type system enforcement of capability specification

For readers interested in theory, Jo is based on the model of [_contextual
capabilities_](https://github.com/typescope/contextual-capability).

[1]: https://en.wikipedia.org/wiki/Object-capability_model

## Capability Provision and Control

The capabilities can be provided to a nested scope via the keyword `with` and
controlled via `allow`, as the following example demonstrates:

```jo
def foo() = println "foo"                     // inferred capability: stdout
def bar() = foo()                             // inferred capability: stdout

def baz() = println "baz"                     // inferred capability: stdout

def qux() receives IO.stdout = println "qux"  // explicit capability: only stdout

def main =
  allow none in bar()                  // (1)
  allow IO.stdout in baz()             // (2)
  with IO.stdout = s => pass in qux()  // (3)
```

1. `allow` controls what capabilities are permitted - this fails because `bar` needs `stdout`
2. `allow IO.stdout` permits the `stdout` capability - this succeeds
3. `with` provides a capability value - here redirecting output to a no-op

Saved as `allow.jo`, the listing is rejected with one error, for the first statement of `main`:

```
---------- Error at allow.jo:9:17 ---------------
|   allow none in bar()                  // (1)
|                 ^^^^^
|                 Parameter not allowed: stdout

The following is the trace that leads to the problem:
├──   allow none in bar()                  // (1)	[ allow.jo:9:17 ]
│                   ^^^
├── def bar() = foo()                             // inferred capability: stdout	[ allow.jo:2:13 ]
│               ^^^
└── def foo() = println "foo"                     // inferred capability: stdout	[ allow.jo:1:13 ]
                ^^^^^^^


1 error(s), 0 warning(s)
```

The compiler statically verifies that

1. all required capabilities (direct and indirect) are provided.
2. the specification in `allow` and explicit `receives` is followed.

## Fine-grained Confinement

Capabilities can be subdivided arbitrarily. A broad file access capability can be refined into specific operations:

```jo
param readLine: () => Option[String] // (1)

def lineCount(): Int =
  def recur(acc: Int): Int =
    match readLine()
      case Some _ => recur(acc + 1)
      case None   => acc
  recur(0)

def foo() receives os =
  val file = os.open("data.txt")
  val readLineFun: () => Option[String] =
    () => if file.hasMore() then Some(file.readLine()) else None

  allow none in with readLine = readLineFun in lineCount() // (2)
```

1. A refined capability: only line reading, not full file access
2. `allow none` checks that `lineCount` uses no capabilities beyond `readLine`

There is no limit to how we can subdivide a capability. This is a major difference between capability-based systems and effect systems: capabilities can be both composed and refined, while effects can be only combined for the sake of purity.

## Parametric Capabilities

Capabilities are parameters, enabling easy substitution for testing:

```jo
def report(status: String): Unit =
  println("Status: " + status)  // Uses stdout

// Production: use real stdout
def main =
  report("System ready")

// Testing: capture output for verification
class OutputCapture
  var content: String = ""

def test(): String =
  val captured = new OutputCapture
  val buffer = (s: String) => captured.content = captured.content + s

  with IO.stdout = buffer in report("Test complete")
  captured.content  // Returns captured output for assertion
```

Parametric capabilities enable dependency injection without frameworks while maintaining compile-time safety.

## Confining Untrusted Code

The strongest use of compile-time sandboxing is confining code you do not
trust — third-party plugins, or programs written by an AI agent. Because the
untrusted code can only use the capabilities it is explicitly handed, you give
it exactly what it needs and nothing more. The example below confines
AI-generated code to a single, user-scoped capability:

```jo
//------------------ Interface library ---------------------------
class Order(...)
// get orders for the last N days
param GetOrders: Int => List[Order]                     // (1)

//------------------ Trusted implementation -----------------
defer def aiMain(): Unit receives GetOrders, IO.stdout  // (2)

def frameworkMain() = // (3)
  val db = connect("orders.db")
  val userId = currentUser()
  val restricted = (days: Int) => db.ordersFor(userId, days) // (4)

  // Capture AI code output
  val output: mutable.List[String] = []
  val buffer = (s: String) => output += s

  allow none in
    with GetOrders = restricted, IO.stdout = buffer in aiMain() // (5)

  // ...

//------------------ AI-generated code ----------------------
// The code can only read orders, nothing else
def aiMain(): Unit receives GetOrders, IO.stdout = // (6)
  val orders = GetOrders(30) // orders for last 30 days
  printOrders: orders.select(o => o.state == "open")
```

1. The only capability available to AI code. The interface is compiled to a separate library with no FFI support, the same as the standard library.
2. The signature that the AI-generated code must conform to.
3. The trusted implementation is compiled to a separate library with FFI support.
4. Restricted to this user's orders only
5. Compiler checks: AI code cannot access network, filesystem, or other data
6. The AI-generated code is verified against the interface library without FFI support, then linked with the trusted implementation.

The AI code cannot access the network, filesystem, or other users' data — the compiler enforces this statically. The check covers authority, meaning which resources the code can reach. It does not bound running time, memory use or termination, so those still need runtime limits.

## See Also

- [Two-World Architecture](../security/two-worlds.md)
- [Data Query Agent](../security/examples/data-query-agent.md)
