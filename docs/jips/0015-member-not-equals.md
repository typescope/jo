---
author: Fengyun Liu
status: Accepted
created: 2026-12-20
title: Not-equals through member equality
---

# JIP 0015 — Not-equals Through Member Equality

<JipMeta />

## Summary

Replace the global intrinsic `!=` of [JIP 0010](./0010-intrinsic-not-equals.md)
with a typing rule. When the left operand's type has no `!=` member but has an
`==` method, the compiler types `a != b` as `!(a == b)`. This happens before
any `!=` in scope is considered.

## Motivation

JIP 0010 added this function to namespace `jo`:

```jo
@intrinsic
def (a: T) != [T](b: T): Bool = ...
```

It is an ordinary function found by lookup in scope. Any `!=` closer in scope
hides it. A library that defines `!=` for its own types therefore changes what
`!=` means for every other type in the files that import it.

The data-query templates show the problem. Their query DSL defines `!=` on
columns:

```jo
def (col: Column) != (v: ValueLike): Cond = Neq(col, v)
```

A program that imports the DSL also compares ordinary values:

```jo
import QueryDSL.*

for doc in db.query(Title != "Draft") do      // the DSL's !=
  if doc.title != "Draft" then println(doc.title)
```

The second `!=` works only while `String` has its own `!=` method, because
members are found before functions in scope. A type that relies on the
intrinsic instead loses `!=` in any file that imports the DSL: the lookup finds
the DSL's `!=` and reports `Expect type Column, found = String`.

So a type can rely on the intrinsic only as long as no library in scope defines
`!=`.

The intrinsic also types `!=` differently from `==`. It infers `T` from both
operands and then checks the `==` member separately: it must be
non-polymorphic, take one argument, and accept the already typed right
operand. `a == b` has none of these restrictions.

## Proposal

### Resolution of `a != b`

An infix `a != b` is resolved in this order:

1. If the type of `a` has a `!=` member, call it. This is the existing rule
   for every operator. It includes members from a companion section.
2. Otherwise, if the type of `a` has an `==` method, type `a == b` and negate
   the result. The result of `a == b` must be `Bool`.
3. Otherwise, look up `!=` in scope as for any operator.

If the third step finds nothing, the error says that the type has no `==`
method required by `!=`.

```jo
class Key(value: Int)
  def ==(other: Key): Bool = this.value == other.value

def example: Bool =
  new Key(1) != new Key(2)  // typed as !(new Key(1) == new Key(2))
```

The rule removes the global `!=` function from namespace `jo`.

### Scope of the rule

The rule applies only to the infix form. An explicit call `a.!=(b)` is a
member selection and requires a `!=` member.

### Example

With the rule, the query DSL keeps its `!=`, and ordinary values in the same
file use their own equality:

```jo
import QueryDSL.*

db.query(Title != "Draft" && OwnerId > 0)        // Column has no ==: the DSL's !=
db.query(All).filter(doc => doc.title != "Draft") // String has ==: !(doc.title == "Draft")
```

## Justification

### `!=` follows `==`

`a != b` finds equality where `a == b` finds it: on the operand type. Its
meaning no longer depends on what else is in scope. A library can define `!=`
for its own types without affecting other types.

### Members before functions in scope

For a type with an `==` method, a `!=` function in scope is no longer used.
This matches the existing rule that a member beats a function in scope for
every operator. A type that needs a different inequality defines a `!=`
member.

## Compatibility

- Where a `!=` function in scope was used for a type that has an `==` method,
  `a != b` now negates that `==` instead. In the code we know of, this only
  affects a test written for JIP 0010.
- The global `jo.!=` no longer exists. The old intrinsic was expanded during
  type checking, so compiled code should not refer to it. The change ships with
  Jo 0.15.0, which requires recompiled libraries for SAST 3.0 anyway.

## Related work

[Kotlin](https://kotlinlang.org/spec/expressions.html#value-equality-expressions)
defines `a != b` as `!(a == b)` in the language rather than through a library
function. [C++](https://eel.is/c++draft/over.match.oper#10) rewrites
inequality through an equality operator found for the operand types.

## Implementation

Implemented in [#251](https://github.com/typescope/jo/pull/251).
