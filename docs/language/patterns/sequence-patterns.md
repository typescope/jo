# Sequence Patterns

Sequence patterns match sequences by matching individual elements and subsequences against patterns.

## Syntax

```ebnf
sequence_pattern = "[" [sequence_items] "]"

sequence_items = sequence_item {"," sequence_item}

sequence_item = atom_pattern
              | repeat_pattern

atom_pattern = pattern

repeat_pattern = ".." [ident] ["while" pattern]
```

## Overview

Sequence patterns consist of **sequence item patterns** that match elements or subsequences:

1. **Atom patterns** - Match a single element
2. **Repeat patterns** - Match zero or more elements, optional with a condition

## Scrutinee Type Requirements

For a type `C` to be used as a scrutinee in sequence patterns, it must conform to the following signature:

```jo
def size: Int
def get(i: Int): T
def slice(from: Int, len: Int): Any
```

Where:

- `size` returns the number of elements in the sequence
- `get(i)` returns the element at index `i` of type `T`
- `slice(from, len)` returns a subsequence starting at index `from` with length `len` (can be a different type from `C`)

Types that implement these operations (such as `List`) can be matched against sequence patterns.

## Atom Patterns

**Syntax:** Any pattern that matches a single element

Atom patterns match exactly one element in the sequence at the corresponding position.

```jo
match list
case [] => "empty"
case [x] => "singleton: " + x
case [1, 2, 3] => "exactly [1, 2, 3]"
case [Some(x), None, y] => "three elements with nested patterns"

match users
case [User(name, age), _] =>
  "First user: " + name
end
```

## Repeat Patterns

**Syntax:** `..` or `..xs`

Repeat patterns match zero or more consecutive elements in a sequence.

```jo
match list
case [..] => "matches any list"
case [..xs] => "binds entire list to xs"
case [x, ..] => "at least one element"
case [x, ..rest] => "head and tail"
case [.., last] => "at least one element, bind last"
case [first, .., last] => "at least two elements"
```

## Guarded Repeat Patterns

**Syntax:** `.. while pattern` or `..xs while pattern`

Guarded repeat patterns match zero or more consecutive elements **while** each element matches the guard pattern.

```jo
match numbers
case [..zeros while 0, ..rest] =>
  // matches leading zeros
  "Stripped leading zeros"

case [..positives while (x if x > 0), ..rest] =>
  // matches while elements are positive
  "Leading positive numbers"
end

match tokens
case [..spaces while ' ', first, ..rest] =>
  // skip leading spaces
  processToken(first)
end
```

### Guard Semantics

The guard pattern is tested against each element in sequence. **The guard itself defines when to stop** - matching continues while the guard holds and stops when:

- An element doesn't match the guard pattern, or
- The end of the sequence is reached

The guard provides explicit control over the repeat boundary. If the guarded repeat consumes elements needed by following patterns, the overall pattern fails.

**Variables bound inside the guard pattern are not visible outside it.** Only the subsequence binder (`..xs`) and following atom bindings are in scope in the case body:

```jo
match list
case [..matched while Some(x), ..rest] =>
  // matched: List[Option[T]] - the matched subsequence
  // rest: remaining elements
  // x: NOT available — only used during per-element guard evaluation
  matched.length
end
```

### Guarded vs Unguarded Behavior

The key difference between guarded and unguarded repeats:

```jo
// Unguarded: cooperative with following patterns
match [1, 2, 3, 4]
case [..xs, 4] =>
  // ✓ Matches: xs = [1, 2, 3], leaves 4 for the atom pattern
end

// Guarded: strict, follows the guard
match [1, 2, 3, 4]
case [.. while (x if x > 0), 4] =>
  // ✗ Fails: guard matches all elements [1,2,3,4], nothing left for 4
end

match [1, 2, 3, 0]
case [.. while (x if x > 0), rest] =>
  // ✓ Matches: guard matches [1,2,3], stops at 0, rest = 0
  // Note: rest is an atom pattern matching single element 0
end

match [1, 2, 3, 0]
case [.. while (x if x > 0), 0] =>
  // ✓ Matches: guard matches [1,2,3], then 0 matches
end
```

## Determinism Rules

A sequence pattern must be **deterministic** - there must be exactly one way to match it against any sequence.

### Repeat Pattern Determinism

A repeat pattern (guarded or unguarded) is deterministic if one of the following holds:

1. **It is the last pattern** in the sequence
   ```jo
   [x, y, ..]              // ok
   [x, ..xs]               // ok
   ```

2. **It is followed only by atom patterns** (no other repeats)
   ```jo
   [.., x, y]              // ok
   [..xs, 1, 2, 3]         // ok
   [..xs, Some(y), z]      // ok
   ```

3. **It is explicitly guarded**
   ```jo
   [.. while p, ..rest]              // ok: both rules apply
   [..xs while (x if x > 0), ..ys]   // ok
   [.. while even, .. while odd]     // ok
   ```

### Invalid Patterns (Non-deterministic)

Patterns that violate determinism are rejected:

```jo
// error: the first repeat is not deterministic
// (not last, not only atoms follow, not guarded)
case [.., ..] => ...
case [..xs, ..ys] => ...
case [..xs, y, ..zs] => ...

// error: the first repeat is not deterministic
case [.., .. while p] => ...

// ok: the first repeat is guarded
case [.. while p, ..] => ...
case [.. while p, ..xs] => ...
case [.. while p, y, ..zs] => ...
```

## Matching Semantics

When a pattern is deterministic, matching proceeds left-to-right:

1. **Unguarded repeat followed by atoms**: Minimally match to allow following atoms to succeed
   ```jo
   [..xs, 1, 2]  // xs matches minimally so [1, 2] can match at end
   ```
   The repeat is "cooperative" - it tries to leave elements for following patterns.

2. **Guarded repeat**: Match strictly according to the guard
   ```jo
   [.. while (x if x > 0), ..rest]  // stops at the first x <= 0
   ```
   The guard defines the boundary explicitly. If the guard consumes all elements, following patterns will fail to match.

3. **Final repeat** (unguarded): Greedily take all remaining elements
   ```jo
   [x, y, ..rest]  // rest gets everything after x and y
   ```

## Variable Binding

### Repeat Pattern Variables

Unguarded repeat patterns can bind the matched subsequence to a variable:

```jo
match list
case [..] =>
  // No binding, just matches
  "any list"

case [..xs] =>
  // xs: List[T] - bound to entire list
  "length: " + xs.length

case [first, ..middle, last] =>
  // first: T
  // middle: List[T]
  // last: T
  process(first, middle, last)
end
```

### Guarded Repeat Pattern Variables

Guarded repeat patterns can also bind the matched subsequence:

```jo
match numbers
case [..positives while (x if x > 0), ..rest] =>
  // positives: List[Int] - all leading positive numbers
  // rest: List[Int] - remaining numbers
  "Found " + positives.length + " positive numbers"
end
```

**Important:** Variables bound **within the guard pattern** are not visible outside:

```jo
match list
case [..matched while Some(x), ..rest] =>
  // matched: List[Option[T]] - bound to matched subsequence
  // x: NOT available here - only used during matching
  // rest: List[Option[T]] - remaining elements
  matched.length
end

match pairs
case [..small while (a ~ b if a < 5), next] =>
  // small: List[Int ~ Int] - the leading pairs whose first component is below 5
  // a, b: NOT available - only used during guard matching
  // next: Int ~ Int - the one element that follows
  small.length
end
```

A guarded repeat takes every leading element its guard accepts and gives none back.
A pattern that follows it matches only if the guard fails on that element. With the guard `(a ~ b)`, which accepts every pair, nothing would be left for `next`.

## See Also

- [Pattern Forms](pattern-forms.md) - Overview of all pattern forms
- [Flow Typing](flow-typing.md) - Flow scope and definite binding rules
- [Pattern Definitions](../definitions/pattern-definitions.md) - Reusable patterns
