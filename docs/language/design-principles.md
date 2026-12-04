# Design Principles

This document outlines the core design principles that guide Jo's language design decisions.

## 1. Local Reasoning

**Principle:** The behavior of code should be understandable by examining the code locally, without needing to search through distant parts of the codebase.

::: info Why this matters

Many languages with implicit features (Scala implicits, Haskell type classes, Swift extensions, Rust traits) require searching through imports and lexical scope to determine what methods are available on a value. This breaks local reasoning:

```scala
// Scala example - hard to understand without checking imports
val point = Point(3, 4)
point.draw()  // Where does draw() come from? Must check imports!
```

The same expression `point.draw()` may succeed or fail depending on what's imported in the current module. This makes code hard to understand, maintain, and refactor.

Global variables in most languages also break local reasoning, complicating
or even compromising the design of correct and secure systems.

Local reasoning is fundamental to rigorous reasoning about correctness and security,
as well as to the readability and long-term maintainability of programs.
:::
## 2. Type Safety

**Principle:** A program is either rejected by the type checker with helpful errors or accepted and free of type errors at runtime.

Type safety does not rule out every runtime failure. A few library operations abort on
invalid input, such as `.toInt` on a malformed string, and foreign code reached through
interop is outside the type checker's guarantees.

::: info The success of type systems

Static type checking is widely recognized as beneficial. It prevents common programming
mistakes, improves maintainability, and enables faster programs.

For security, type safety is particularly important. It enables reasoning
about security and designing secure systems based on types. In particular,
type tests and type casts should be forbidden for untrusted code (transitively),
because they break type abstraction and may leak data in unexpected ways.

In the age of AI agents, static type checking can provide helpful feedback
to improve the efficiency of code generation.
:::
## 3. Freedom with Check

**Principle:** Programmers should have powerful features and more freedom in
prototyping, but the language should provide checking mechanisms to prevent misuse.

**Implication**: Never introduce a powerful feature if it is prone to misuse and no checks are effective.

::: info Prototyping versus production

In prototyping, programmers usually want more freedom and fewer restrictions.
In contrast, for production systems, programmers want more restrictions and safety checks.

Example: should the result type of a function be declared explicitly?

The only reasonable way to satisfy both needs is to make the stricter rules optional.
The compiler is permissive by default. [Additional checks](../usage/reference/compiler-options.md#additional-checks)
such as `--explicit-return-type` can be enabled to tighten the rules.

The language enforces the following invariant:
_A program that is valid with additional checks enabled should also be valid without them and remain semantically equivalent_.

In language evolution, new features should start with the more conservative rules and gradually relax as they mature.
:::
## 4. Explicitness over Implicitness

**Principle:** The compiler should not perform complex guessing. Users should make their intent clear when it's not obvious.

::: info Equality should not be implicit

One thing that the language should not implicitly assume is equality.
Equality of user-defined types is an important design decision specific to the user's program.

The danger with equality comes from the very different semantics in different contexts:

- whether two heap objects have the same address
- whether two heap objects are structurally the same
- whether two values refer to the same entity in a domain via some rigid designator, e.g. user id.

It is extremely dangerous to have a universal `==` to compare two arbitrary values.
Compiler-synthesized equality for user-defined types makes equality implicit and is
therefore avoided. A class has `==` only if it defines that method. Library code such as
list equality obtains its `Eq[T]` from the element type's own `==` method.
:::

By this principle, the compiler should avoid complex type guessing, which leads to simple and predictable type inference.

## 5. Naming Discipline

**Principle:** Naming and name resolution should follow strict, predictable rules.

::: info Why naming is important

Naming is the most fundamental mechanism of abstraction in both programming
and natural languages. Communication, reasoning and understanding are all
based on names.

A simple, solid, and consistent naming mechanism will greatly facilitate
development and maintainability.
:::
## 6. Semantic Lucidity

**Principle:** Language semantics must be intuitive, mathematically clear and platform-independent.

**Benefits**:

- Platform portability
- Safe optimization
- Readability and long-term maintainability

## 7. Alan Kay's Rule

**Principle:** "Simple things should be simple, complex things should be possible".

::: info Optimize for simple and common cases

Language design needs to optimize usability for simple and common use cases.
For example, polymorphic code is not the common use case. Obscure language
features and complex code synthesis for polymorphic code make the code
even more difficult to understand and complicates the language.
:::

## 8. Engineering Simplicity

**Principle:** Language features and compiler implementation should aim for engineering simplicity.

::: info Simplicity and reliability
The price of reliability is the pursuit of the utmost simplicity. — Tony Hoare, [The Emperor’s Old Clothes](https://dl.acm.org/doi/10.1145/358549.358561)
:::
