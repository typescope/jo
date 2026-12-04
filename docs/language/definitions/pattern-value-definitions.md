# Pattern Value Definitions

A pattern value definition uses a pattern to destructure the value produced by the block expression. All variables bound by the pattern become available in the enclosing scope.

## Basic Usage

Destructure structured data:

```jo
// Tuple destructuring
val Point(x, y) = getPoint()
// x and y are now bound and available
println(x)
println(y)

// Class destructuring
val User(name, email, age) = getUser()
println("User: " + name)
println("Email: " + email)

// Nested destructuring
val Node(left, value, right) = tree.root
// left, value, and right are all bound
```

## Pattern Forms

Any simple pattern can be used (but not guards or assignments):

```jo
// Apply pattern
val Some(value) = maybeValue

// Bind pattern
val point @ Point(x, y) = getPoint()
// point, x, and y are all bound

// Sequence pattern
val [first, second, ..rest] = getList()
```

::: warning Only simple patterns

Only a simple pattern is allowed. Guards and assignments are not allowed
in pattern value definitions.

```jo
val Point x y = ...               // ok

val Point x y if x > 0 = ...      // error: guard not allowed

val Point x y then x = ... = ...  // error: assignment not allowed
```
:::

::: warning Only `val`

Pattern variables are immutable, so a pattern value definition always uses
`val`. To update the bound values later, copy them into mutable variables:

```jo
var q ~ r = divide(17, 5)    // error: pattern variables are immutable

val q0 ~ r0 = divide(17, 5)  // ok
var q = q0
```
:::

::: info

`val x = ...` and `val x: T = ...` remain ordinary value definitions.
They are not treated as pattern value definitions.
:::

## Semantics

**Runtime Behavior:**

- If the pattern match fails, it is a runtime error
- All variables bound by the pattern are introduced into the current scope
- The block expression is evaluated once

```jo
// ok: pattern always matches
val Point(x, y) = Point(10, 20)

// warning: fails at runtime if getValue() does not return a Point
val Point(x, y) = getValue()
```

## Exhaustivity Check

The compiler performs exhaustivity checking on pattern value definitions to detect patterns that may fail at runtime:

```jo
// warning: the pattern value definition will fail for the case: None
val Some(x) = getOption()

// warning: the pattern value definition will fail for the case: List[Int] of size = 0
val [head, ..tail] = getList()

// ok: exhaustive when getPoint() returns Point
val Point(x, y) = getPoint()
```

## Error Handling

A pattern value definition aborts at runtime on match failure:

```jo
val opt: Option[Int] = None
val Some(x) = opt  // warning at compile time, aborts at runtime
```

For safer code, prefer:

1. **Match expressions** for fallible destructuring
2. **Type annotations** to ensure correct types
3. **Option types** to handle absence

```jo
// Safe with match
val coords: Option[Pair[Int, Int]] = match getPointOrNull()
  case Point(x, y) => Some(Pair(x, y))
  case _ => None
end

// Safe with type constraint
def requirePoint(value: Point): Unit =
  val Point(x, y) = value  // ok: type guarantees match
  process(x, y)
```

## See Also

- [Pattern Language](../patterns/overview.md) - For pattern syntax
- [Value Definitions](value-definitions.md) - For simple value bindings
- [Match Expressions](../expressions/phrases.md#match) - For safe destructuring
