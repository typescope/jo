# Lambda Types

Lambda types are the types of anonymous functions. They specify parameter types,
return type, and which context parameters are received at the call site.

## Syntax

```ebnf
lambda_type = "(" [param_types] ")" "=>" type [receives_clause]
            | type "=>" type [receives_clause]
receives_clause = "receives" (qualid {"," qualid} | "none")
param_types = type {"," type}
```

Single-parameter form omits the parentheses:

```jo
type Incrementer = Int => Int
type Handler     = (String, Int) => Unit
type Producer    = () => String
type Predicate[T] = T => Bool
type Processor   = String => String receives IO.stdout
type Callback    = () => Unit receives logger
```

## Subtyping

Lambda types are covariant in the return type and contravariant in each parameter type:

```
            C <: A       B <: D
  ---------------------------------------  S-Lambda1
           A => B     <:   C => D

         C <: A       B <: D       ∅ ⊂ ps ⊆ qs
  --------------------------------------------------  S-Lambda2
   A => B receives ps     <:      C => D receives qs
```

The `receives` clause is part of the type.
A lambda type without a `receives` clause is the same as one with `receives none`.
A lambda type with a non-empty `receives` clause
conforms to one whose `receives` clause lists the same context parameters or more:

- `(A => B receives p)` <: `(A => B receives p, q)`
- `(A => B)` is NOT a subtype of `(A => B receives p)`

A lambda without `receives` takes no context at call sites, while a lambda with `receives`
receives the context from each caller as a hidden argument, so the two are not
interchangeable. To pass a lambda without `receives` where a receiving one is expected,
eta-expand it: `x => g(x)`.

## Context Parameters

Context parameters listed in the `receives` clause are supplied at each **call site**,
not captured at creation:

```jo
type Logger = String => Unit receives IO.stdout

val log: Logger = msg => println("[LOG] " + msg)

// IO.stdout from ambient scope
log("hello")

// IO.stdout overridden at call site
with IO.stdout = customOutput in log("hello")
```

Context parameters **not** listed in `receives` are captured at lambda creation time,
like ordinary closure variables:

```jo
type Processor = String => String receives IO.stdout

// logger is not in receives — captured at creation
val processor: Processor = msg =>
  logger.log("Processing: " + msg)
  msg.toUpper

// IO.stdout is provided at each call site
with IO.stdout = customOutput in processor("hello")
```

## Deferred Computation

A function with no arguments has type `() => T`. Write an explicit lambda
to defer an expression of type `T`:

```jo
val compute: () => Int = () => 42
val value = compute()
```

## See Also

- [Duck Types](duck-types.md) - Flexible parameter conversion
- [Type Adaptation](type-adaptation.md) - Expected-type conversions
- [Interface Definitions](../definitions/interface-definitions.md) - Lambda literal adaptation to single-abstract-method interfaces
