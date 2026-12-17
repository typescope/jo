---
author: Fengyun Liu
status: Accepted
created: 2026-12-17
title: Removing extensions and extension types
---

# JIP 0014 — Removing Extensions and Extension Types

<JipMeta />

## Summary

This JIP proposes to remove the general support for extensions and extension types.
In contrast, we only allow extension methods for union types and abstract named
types defined in their companion sections.

As a result, the following design invariant holds:

> There is a single place to define dot-selected members for a type.

As a consequence, it is impossible to add dot-selected members for an existing
type defined in a different library. This is an intentional design choice.

## Language design in AI age

Large-language models (LLM) have changed parameters in language design. As human
programmers are no longer writing code themselves, saving typing strokes alone
cannot be justified anymore. In contrast, code understanding for both AI and human
beings is becoming important.

In this respect, syntactic sugars need to be put under close scrutiny. If a
syntactic sugar harms code understanding, it will be difficult to be justified
as a good language feature.

Meta-programming, both compile-time macros and runtime reflection, should be
avoided if possible. The same goes for powerful control-flow effects, e.g.,
call/cc, delimited control and algebraic effects. These langauge features are
known to make reasoning about programs difficult for human beings. I assume
they are also difficult for LLMs. As we depend more and more on LLMs to develop
and maintain software, removing complexities at the root is a justifiable move.

## The merit of dot-selection syntax

The dot-selection syntax populated by object-oriented programming has
unquestionable appeal for both writing and reading code. Contrast

    opt.map(f).getOrElse(0)

with

    Option.getOrElse(Option.map opt f)

The former follows data flow order, uses fewer parentheses and read linearly
from left to right. The `|>` operator in function programming langauges restores
the data flow order:

    opt |> Option.map f |> Option.value ~default:0.

However, compared to the dot-selection syntax, it still increases cognitive load
in parsing and understanding the code, due to the module name `Option`, if we
ignore the inconvenience writing the code.


For Jo, the dot-selection syntax is used to define protocols for duck types,
autos, sequence patterns and for-loops. For example, the function `println`
takes an argument of the type `StringLike`, which is defined in the standard
library as follows:

    type StringLike = String :- [.toString]

This is convenient, because the contract is only depends on the member name. The
concrete signature can vary: for example `List.toString` takes auto parameters
for members of the list:

    def toString(auto showT: Show[T] with [[T].toString]): String = ...

In the above, the auto candiate `[T].toString` tells the compiler to try to use
the member `toString` of the type `T` as an instance of the type class
`Show[T]` if none is provided.

Given that dot-selection syntax is convenient and important, it is important
that Jo supports the syntax for common types, e.g. class types and union types.

## Dot-selection syntax for union types

While classes and interfaces naturally have members, how to support
dot-selection syntax for union types poses a challenge?

    union Option[T] = Some(v: T) | None

### The interface approach

One possible design is to follow Scala enums to desugar the union type `Option`
as an interface; `Some` and `None` as a class and an object respectively
implementing the interface. We did not follow the approach for several reasons.

First, we want to keep a simple mental model: an algebraic data type (ADT) is
just a union type. So a union definition is just a simple sugar:

    type Option[T] = Some[T] | None
    class Some[T](v: T)
    object None

Second, the union type encoding of ADTs naturally support cross-cut and
hierachical union types. If `Option` is an interface, it will be impossible to
create a type `Option[String] | Int` in Jo, because Jo requires the branches of
a union type to be class types or lambda types, never interface types.

Third, the interface encoding would raise the technical challenge of
subtyping. What is the view type of `None` for `Option`? Scala gives the super
interface type `Option[Nothing]` to `None` and mark `Option` as covariant such
that `None` is a subtype of any `Option[T]`. Jo's design tries hard to avoid
variance for generics: it is complex to understand for learners, complex to
implement, complex to use for simple use case (e.g., `copy` method), and it does
not scale to higher-kinded types (think `Option` alone used as a type parameter).

A possible way is to give the view of `Option` from `None` a polymorphic type or
introduce some magic wildcard type. The former has engineering concerns while
the latter could introduce unsoundness to the type system.

Fourth, the interface encoding would open the door to the challenges of GADTs
(Generalized Algebraic Data Type). The complexity and pains related to GADTs in
major functional programming langauges daunted us. We do not want Jo to support
GADTs, nor do we want to fix bugs about them on sleepless nights.

### The extension type approach

The initial design of Jo reflected on the problem and proposed _extension type_,
where a type is bundled with a list of extension methods.

    type Option[T] = (Some[T] | None) :+ [Option.isEmpty, Option.getOrElse]

That sounds like a good design: it captures the essence of the problem, covers
the not only the need to add dot-seleciton to ADTs, and addresses the need to
add extra members to any types anywhere.

But it is exactly its power that poses a problem: Is it really a good idea to
have the ability to add extra members to any types anywhere?

If the answer is negative, then it is questionable whether it's worth having a
special type to support dot-selection syntax for ADTs when other simpler
mechanisms are possible.

## The syntactic sugar for dot-selection

We think the ability to add extra members to any types anywhere is a bad design
in AI age. We admit that dot-selection syntax has many merits, but we do think
the feature of extension methods cause more problems in code understandability
and maintenance than the benefits it brings.

### Cons if unrestricted

- member conflict
- members defined elsewhere and magic scoping rules
-

## Compatibility


## Implementation

Implemented in [#249](https://github.com/typescope/jo/pull/249).
