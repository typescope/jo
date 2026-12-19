---
author: Fengyun Liu
status: Accepted
created: 2026-12-17
title: Removing extension types
---

# JIP 0014 — Removing Extension Types

<JipMeta />

## Summary

This JIP proposes to remove the general support for extensions and extension types.
In contrast, we only allow extension methods for union types and abstract named
types defined in companion sections.

As a result, the following design invariant holds:

> There is a single place to define dot-selected members for a named type.

Moreover, it is impossible to add dot-selected members for an existing
type defined in a different library. This is an intentional design choice.

## Language design in the AI age

Large language models (LLMs) have changed parameters in language design. As human
programmers are no longer writing code themselves, saving typing strokes alone
cannot be justified anymore. In contrast, code understanding for both AI and human
beings is becoming important.

In this respect, syntactic sugars and cosmetics need to be put under close scrutiny. If a
syntactic sugar or cosmetic harms code understanding, it will be difficult to justify
as a good language feature.

Meta-programming, both compile-time macros and runtime reflections, should be
avoided if possible. The same goes for powerful control-flow effects, e.g.,
call/cc, delimited control and algebraic effects. These language features are
known to make reasoning about programs difficult for human beings. I assume
they are also difficult for LLMs. As we depend more and more on LLMs to develop
and maintain software, removing complexities at the root is a justifiable choice.

## The merit of dot-selection syntax

The dot-selection syntax popularized by object-oriented programming has
undeniable appeal for both writing and reading code. Contrast

```jo
opt.map(f).getOrElse(0)
```

with

```jo
Option.getOrElse(Option.map(opt, f), 0)
```

The former follows data flow order, uses fewer parentheses and reads linearly
from left to right. The `|>` operator in functional programming languages restores
the data flow order:

```ocaml
opt |> Option.map f |> Option.value ~default:0
```

However, compared to the dot-selection syntax, it still increases cognitive load
in parsing and understanding the code, due to the module name `Option`, if we
ignore the inconvenience of writing the code.

For Jo, the dot-selection syntax is used to define protocols for duck types,
autos, sequence patterns and for-loops. For example, the function `println`
takes an argument of the type `StringLike`, which is defined in the standard
library as follows:

```jo
type StringLike = String :- [.toString]
```

This is convenient, because the contract only depends on the member name. The
concrete signature can vary: for example `List.toString` takes auto parameters
for members of the list:

```jo
def toString(auto showT: Show[T] with [[T].toString]): String = ...
```

In the above, the auto candidate `[T].toString` tells the compiler to try to use
the member `toString` of the type `T` as an instance of the type class
`Show[T]` if none is provided.

Given that dot-selection syntax is convenient and widely used, it is important
that Jo supports the syntax for common types.

## Dot-selection syntax for ADTs

While classes and interfaces naturally have members, how to support
dot-selection syntax for algebraic data types (ADTs) poses a challenge.

```jo
union Option[T] = Some(v: T) | None
```

In the following, we analyze different approaches that enable adding members
to types.

### The interface approach

One possible design is to follow Scala enums to desugar the union type `Option`
as an interface and `Some`/`None` as class/object
implementing the interface. We do not follow the approach for several reasons.

First, we want to keep a simple mental model: _an ADT is just a union type_. So
a union definition is just a simple sugar:

```jo
type Option[T] = Some[T] | None
class Some[T](v: T)
object None
```

Second, the union type encoding of ADTs naturally supports cross-cut and
hierarchical ADTs. If `Option` is an interface, it will be impossible to
create a type `Option[String] | Int` in Jo, because Jo requires the branches of
a union type to be class/union/lambda types, never interface types. We could
create an exception here, but it pays a price of complexity.

Third, the interface encoding would raise the technical challenge of
subtyping. What is the view type of `None` for `Option`? Scala gives the super
interface type `Option[Nothing]` to `None` and marks `Option` covariant such
that `None` is a subtype of any `Option[T]`.

Jo's design tries hard to avoid
variance for generics: it is difficult to understand for learners, complex to
implement, cumbersome to use for simple use cases (e.g., `copy` method), and it does
not scale to higher-kinded types (think `Option` alone used as a type parameter).

A possible way is to give the view of `Option` from `None` a polymorphic type or
introduce some magic wildcard type. The former introduces compiler complexities
while the latter could introduce unsoundness to the type system if implemented
without enough care.

Fourth, the interface encoding would open the door to the challenges of [GADTs](https://en.wikipedia.org/wiki/Generalized_algebraic_data_type)
(Generalized Algebraic Data Types). The complexity and pains related to GADTs in
major functional programming languages daunted us. We do not want Jo to support
GADTs, nor do we want to fix bugs about them on sleepless nights.

### The Go approach

Even though Go does not natively support ADTs, I call it the Go approach because
it is the idiomatic approach to define members for types in Go.

```go
type Shape struct{ W, H float64 }

func (s *Shape) Area() float64      { return s.W * s.H }


s := Shape{W: 3, H: 4}
fmt.Println(s.Area()) // 12
```

Go allows defining the member functions in the same package as the type. There
is no way to add members to foreign types. It upholds the invariant that there
is a unique place where the members of a type are defined.

### The typeclass approach

While the concept of typeclass originally comes from Haskell, Rust popularizes
_the typeclass approach_ to add members to types.

```rust
pub enum Shape {
    Circle(f64),
    Rect(f64, f64),
}

pub trait Area {
    fn area(&self) -> f64;                // required

    fn describe(&self) -> String {        // default method
        format!("area {:.1}", self.area())
    }
}

impl Area for Shape {
    fn area(&self) -> f64 {
        match self {
            Shape::Circle(r) => std::f64::consts::PI * r * r,
            Shape::Rect(w, h) => w * h,
        }
    }
}

let s = Shape::Rect(3.0, 4.0);
println!("{}", s.area());                 // 12
```

The type `Shape` gets the member `area` because there is an implementation of
the trait `Area` for it.

The compiler has a global view of what impls exist for what types, and therefore it
can pick up (or derive) the right one when it is needed to resolve a member
selection.

[orphan]: https://rust-lang.github.io/rfcs/2451-re-rebalancing-coherence.html

The [orphan rules][orphan] in Rust require that the implementation of a trait for a type
is located in the same crate that owns the type or owns the trait. It is an error if
there are overlapping implementations. The restrictions make the mechanism more
principled than in Swift, where it is possible to define extensions for any
types anywhere.

This is a powerful mechanism that goes far beyond adding members to ADTs. In
fact, it is cumbersome to do the trait-impl ceremony if the use case is to just
add an ad-hoc member to an ADT. That is why Rust also supports _inherent impls_,
which is similar to the Go approach:

```rust
enum Shape {
    Circle(f64),
    Rect(f64, f64),
}

impl Shape {
    const UNIT: Shape = Shape::Circle(1.0);      // associated constant

    fn square(s: f64) -> Shape {                 // associated function: Shape::square(2.0)
        Shape::Rect(s, s)
    }

    fn area(&self) -> f64 {                      // method: shape.area()
        match self {
            Shape::Circle(r) => std::f64::consts::PI * r * r,
            Shape::Rect(w, h) => w * h,
        }
    }
}
```


### The extension type approach

The initial design of Jo reflected on the problem and proposed _extension types_,
where a type is bundled with a list of extension methods.

```jo
type Option[T] = (Some[T] | None) :+ [Option.isEmpty, Option.getOrElse]
```

That sounds like a good design: it captures the essence of the problem, covers
not only the need to add dot-selection to ADTs, but also the need to
add extra members to any types anywhere.

But it is exactly this expressive power that poses a problem: Is it really a
good idea to have the ability to add extra members to any types anywhere?

As we will argue below, we believe the answer is negative. Consequently, it is
questionable whether it's worth having a special type to support dot-selection
syntax for ADTs when a simpler mechanism similar to Go's approach is possible.

## Arbitrary extensions are bad

While dot-selection syntax brings several benefits, we think the ability to add
extra members to any types anywhere is a bad language cosmetic that causes more
problems in code understanding than the benefits it brings.

First, it obscures language semantics. An extension type `T :+ [...]` is
interchangeable with `T`, but an extension method takes precedence over a member
of `T` with the same name:

```jo
type ExtBox[T] = Box[T] :+ [BoxOps.show!]
```

The same object now has two meanings for `.show`, depending on whether its
static type is `Box[T]` or `ExtBox[T]`. The definition of the class `Box` no
longer tells what `.show` does.

Extensions in Swift and traits in Rust have a related problem: the meaning of a
member selection depends on the imports in effect and not only on the type of the
receiver. In addition, Rust needs the [orphan rules][orphan] to prevent
conflicting implementations in separately compiled crates. The rules are
[controversial](https://github.com/Ixrec/rust-orphan-rules).

Second, it makes code discovery difficult, while simple and reliable rules for code discovery is
essential in code understanding. When it is possible to add new members to a
type in places other than where the type is defined, it creates a hurdle to
figure out where the member is defined. The invariant that members of a type are
only defined where the type is defined helps in reasoning about and learning the
code.

Third, the feature introduces unnecessary language and compiler complexities. As
all members of a type form a virtual name space, the members scattered in
multiple places give rise to problems about precedence, conflicts, visibility,
etc. For extension types, Jo needed a precedence rule, the marker `!` and the
annotation `@shadow` just to deal with name conflicts.

Given that the common use cases of dot-selection are already covered by
restricting member definitions to type definitions as in the Go approach, we
think there is no need to support a more general mechanism to add members to
types in modern language design.

## The Proposal

This JIP essentially follows the Go approach, where the members for a named type
`T` must be defined in its companion section `T`.

```jo
union Option[T] = None | Some(value: T)

section Option
  def [T](opt: Option[T]) map[U](f: T => U): Option[U] =
    match opt
    case None => None
    case Some(value) => Some(f(value))
end
```

Jo further restricts that `T` must directly denote a union type or be an
abstract type itself. The restriction ensures that it is only possible to add
members to types without members. It upholds the invariant that members of a
named type may only be defined in a unique place.

### Removed features

- Extension types are removed
- The `extension` syntactic sugar and the keyword are removed
- The syntactic sugar to define members for union definitions is removed

The last two removals also fix an uneasy detail in the syntactic sugar: usage of
the magic name `this`, which is similar to `this` inside a class, but has
subtle differences: e.g., it does not support eliding `this` when calling a
member method.

### Cross-cutting unions

The members belong to the named type, not to the classes in the union. As a
class may appear in multiple unions, each union can have its own members. For
example, the same error may occur in different operations:

```jo
class NotFound(path: String)
class Timeout(seconds: Int)
class SyntaxError(line: Int)

type FetchError = NotFound | Timeout

section FetchError
  def (error: FetchError) canRetry: Bool =
    match error
    case _: NotFound => false
    case _: Timeout => true
end

type ParseError = NotFound | SyntaxError

section ParseError
  def (error: ParseError) line: Int =
    match error
    case _: NotFound => 0
    case e: SyntaxError => e.line
end
```

Whether to retry is a question about fetching, and the line number is a question
about parsing. Neither is a member of the class `NotFound`. They become
available when a value is used as a `FetchError` or a `ParseError`:

```jo
def report(missing: NotFound): Unit =
  // missing.canRetry       // error: `NotFound` has no member `canRetry`

  val fetchError: FetchError = missing
  println fetchError.canRetry

  val parseError: ParseError = missing
  println parseError.line
```

If a class inherited the members of the unions it belongs to, its members would
depend on which unions exist, and two unions could provide conflicting members.

## Compatibility

This is a source and SAST incompatible change. Libraries would require
republishing.

## Implementation

Implemented in [#249](https://github.com/typescope/jo/pull/249).
