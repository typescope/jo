# Two-World Architecture

Jo's security guarantee rests on a hard separation between two compilation worlds.
Code in the **confined world** is type-checked against confined libraries only and
cannot access FFI. Code in the **trusted world** may use FFI and provides the
capability objects that cross the boundary.

## Structure

The confined world contains the libraries that AI code can depend on — no FFI, no system access. The trusted world contains the harness, which is the trusted implementation of the interface library and has full FFI access. Capabilities cross the boundary at run time: the harness passes them to confined code when it calls it.

<img src="/img/two-worlds.svg" alt="Two-world architecture: capabilities flow from the trusted world to the confined world, linked after type checking" style="max-width:100%;height:auto" />

The `link` connection binds a `defer def` to its implementation at **link time, after type checking**. There are no
dynamic imports, no reflection, and no runtime class loading across the boundary.

::: info Transitive closure
A confined library may only depend on other confined libraries. If `ai_code.jo` tries to import anything that transitively reaches a trusted library, compilation fails with a type error. The boundary extends to every library the AI code uses — adding a new confined library cannot accidentally introduce a trusted dependency.
:::

## Information Flow at Runtime

At runtime the harness constructs an attenuated capability, invokes confined code with only what the `defer def` declared, and the user-scoping is applied transparently before any database access:

<svg viewBox="0 0 780 280" xmlns="http://www.w3.org/2000/svg" style="max-width:100%;font-family:inherit">
  <!-- Trusted is green and confined is amber, as in the diagram above. The
       flow-label class in the theme keeps lifelines from striking out labels. -->
  <defs>
    <marker id="fw" markerUnits="userSpaceOnUse" markerWidth="10" markerHeight="8" refX="9" refY="4" orient="auto">
      <path d="M0,0 L10,4 L0,8 Z" fill="var(--jo-granted)"/>
    </marker>
    <marker id="bk" markerUnits="userSpaceOnUse" markerWidth="10" markerHeight="8" refX="9" refY="4" orient="auto">
      <path d="M0,0 L10,4 L0,8 Z" fill="var(--jo-confined)"/>
    </marker>
    <marker id="rt" markerUnits="userSpaceOnUse" markerWidth="10" markerHeight="8" refX="9" refY="4" orient="auto">
      <path d="M0,0 L10,4 L0,8 Z" fill="var(--vp-c-text-2)"/>
    </marker>
  </defs>

  <!-- Swimlane headers -->
  <rect x="0" y="0" width="260" height="40" fill="var(--jo-granted-soft)" rx="0"/>
  <text x="130" y="26" text-anchor="middle" font-size="14" font-weight="700" fill="var(--jo-granted)">Framework (Trusted)</text>

  <rect x="260" y="0" width="260" height="40" fill="var(--jo-confined-soft)" rx="0"/>
  <text x="390" y="26" text-anchor="middle" font-size="14" font-weight="700" fill="var(--jo-confined)">aiMain() (Confined)</text>

  <rect x="520" y="0" width="260" height="40" fill="var(--vp-c-bg-soft)" rx="0"/>
  <text x="650" y="26" text-anchor="middle" font-size="14" font-weight="700" fill="var(--vp-c-text-1)">Database</text>

  <!-- Swimlane dividers -->
  <line x1="260" y1="0" x2="260" y2="280" stroke="var(--vp-c-divider)" stroke-width="1"/>
  <line x1="520" y1="0" x2="520" y2="280" stroke="var(--vp-c-divider)" stroke-width="1"/>

  <!-- Lifelines -->
  <line x1="130" y1="40" x2="130" y2="280" stroke="var(--jo-granted)" stroke-width="1" stroke-dasharray="4,4" opacity="0.5"/>
  <line x1="390" y1="40" x2="390" y2="280" stroke="var(--jo-confined)" stroke-width="1" stroke-dasharray="4,4" opacity="0.5"/>
  <line x1="650" y1="40" x2="650" y2="280" stroke="var(--vp-c-text-2)" stroke-width="1" stroke-dasharray="4,4" opacity="0.5"/>

  <!-- Step 1: Attenuate -->
  <rect x="16" y="55" width="228" height="32" rx="5" fill="var(--vp-c-bg)" stroke="var(--jo-granted)" stroke-width="1.5"/>
  <text class="flow-label" x="130" y="76" text-anchor="middle" font-size="12" fill="var(--vp-c-text-1)">new UserScopedOrders(userId, db)</text>

  <!-- Step 2: Invoke aiMain -->
  <line x1="130" y1="110" x2="390" y2="110" stroke="var(--jo-granted)" stroke-width="1.5" marker-end="url(#fw)"/>
  <text class="flow-label" x="260" y="105" text-anchor="middle" font-size="12" fill="var(--jo-granted)">aiMain(ordersApi=api, IO.stdout=buf)</text>
  <text class="flow-label" x="260" y="123" text-anchor="middle" font-size="12" fill="var(--vp-c-text-2)">(allow none enforced)</text>

  <!-- Step 3: ordersApi.query -->
  <line x1="390" y1="150" x2="130" y2="150" stroke="var(--jo-confined)" stroke-width="1.5" marker-end="url(#bk)"/>
  <text class="flow-label" x="260" y="144" text-anchor="middle" font-size="12" fill="var(--jo-confined)">ordersApi.query(30)</text>
  <text class="flow-label" x="390" y="168" text-anchor="middle" font-size="12" fill="var(--vp-c-text-2)" font-style="italic">cannot see userId or db</text>

  <!-- Step 4: DB query -->
  <line x1="130" y1="190" x2="650" y2="190" stroke="var(--jo-granted)" stroke-width="1.5" marker-end="url(#fw)"/>
  <text class="flow-label" x="390" y="184" text-anchor="middle" font-size="12" fill="var(--jo-granted)">SELECT … WHERE user_id = {userId}</text>

  <!-- Step 5: Return rows -->
  <line x1="650" y1="215" x2="130" y2="215" stroke="var(--vp-c-text-2)" stroke-width="1" stroke-dasharray="5,2" marker-end="url(#rt)"/>
  <text class="flow-label" x="390" y="209" text-anchor="middle" font-size="12" fill="var(--vp-c-text-2)">rows</text>

  <!-- Step 6: Return to AI -->
  <line x1="130" y1="245" x2="390" y2="245" stroke="var(--vp-c-text-2)" stroke-width="1" stroke-dasharray="5,2" marker-end="url(#rt)"/>
  <text class="flow-label" x="260" y="239" text-anchor="middle" font-size="12" fill="var(--vp-c-text-2)">List[Order] (this user's rows only)</text>
</svg>

## Linking Mechanism

`defer def` and `--link` work together to connect the two worlds at link time, as part of the build. No capability value exists at that point. Capabilities are passed at run time, when the harness calls the linked function.

**`defer def` — the contract (in the interface library, confined):**

```jo
defer def aiMain(): Unit receives ordersApi, IO.stdout
```

This fixes the contract: what the function is named, what capabilities it may use, and nothing more. AI-generated code cannot declare additional `receives` beyond what the `defer def` permits.

**AI-generated code fulfills the contract (also confined):**

```jo
def aiMain(): Unit receives ordersApi, IO.stdout =
  val data = ordersApi.query(30)
  printOrders: data.select(o => o.state == "open")
```

**`--link` wires the implementation at link time (harness build step):**

```bash
jo compile --python harness.jo --lib lib/ \
  --link Framework.aiMain=MyAI.aiMain \
  -o app.py
```

The compiler verifies that the linked function's signature exactly matches the `defer def` declaration — wrong type, wrong capabilities, or missing implementation are all compile errors. There is no runtime wiring, no dynamic dispatch, and no possibility of substituting a different implementation after the build.

## Complete Example

The following brings all three parts together in one listing, annotated to show which world each section belongs to:

```jo
//------------------ Interface Library (Confined) ---------------------------
class Order(...)

interface OrdersApi                        // (1)
  def query(lastDays: Int): List[Order]
end

param ordersApi: OrdersApi

defer def aiMain(): Unit receives ordersApi, IO.stdout  // (2)

//------------------ Harness (Trusted) --------------------------------------
class UserScopedOrders(userId: Int, db: Database)    // (3)
  def query(lastDays: Int): List[Order] =
    db.query:
      "SELECT * FROM orders WHERE user_id = ? AND date > CURRENT_DATE - ?"
      userId
      lastDays

  view OrdersApi
end

def frameworkMain() =
  val db = connect("orders.db")
  val userId = currentUser()
  val restricted = new UserScopedOrders(userId, db)  // (4)

  val output: mutable.List[String] = []
  val buffer = (s: String) => output += s

  allow none in // (5)
    with ordersApi = restricted, IO.stdout = buffer in aiMain()

//------------------ AI-Generated Code (Confined) ---------------------------
def aiMain(): Unit receives ordersApi, IO.stdout =   // (6)
  val data = ordersApi.query(30)
  printOrders: data.select(o => o.state == "open")
```

1. The only capability interface visible to AI code. The interface library is compiled without FFI support.
2. The `defer def` contract: declares what AI code must implement and which capabilities it may use.
3. Trusted implementation captures `userId` — untrusted code cannot access or inspect it.
4. Capability attenuated: full DB access → user-scoped, read-only.
5. `allow none` checks at compile time that `aiMain()` uses no capabilities beyond `ordersApi` and `IO.stdout`.
6. AI-generated code is type-checked against the interface library only, then linked with the harness.

## See Also

- [Popular Languages Are Unsafe for AI](security-problem.md) — Why generated code needs a bounded interface
- [Language Design](language-design.md) — The language facilities that operate within this architecture
