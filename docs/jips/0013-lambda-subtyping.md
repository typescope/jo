---
author: Fengyun Liu
status: Accepted
created: 2026-12-09
title: Lambda Subtyping
---

# JIP 0013 — Lambda Subtyping

<JipMeta />

## Summary

This JIP changes the subtyping rule for lambda types. Today one rule covers
all lambdas:

```
       C <: A       B <: D       ps ⊆ qs
  ------------------------------------------------
   A => B receives ps     <:    C => D receives qs
```

The type `A => B` is shorthand for `A => B receives none`, a lambda whose
receives set is empty. Under this rule, `A => B` is a subtype of
`A => B receives p`.

This proposal removes that relation. A lambda without `receives` and a lambda
with `receives` are no longer subtypes of each other. Two rules replace the
one above:

```
            C <: A       B <: D
  ---------------------------------------  S-Lambda1
           A => B     <:   C => D

         C <: A       B <: D       ps ⊆ qs ⊂ ∅
  --------------------------------------------------  S-Lambda2
   A => B receives ps     <:      C => D receives qs
```

The rule will surprise programmers, and theoreticians may scoff at it. This
JIP argues that it is the right trade-off.

## Motivation

The old rule works in the SAST interpreter, the reference implementation of
the language semantics. It breaks on backends such as Python:

```jo
def twice(f: (Int => Int receives IO.stdout), n: Int): Int = f(f(n))

def main =
  val g = (x: Int) =>
    println "step"
    x + 1

  println twice(g, 1)
```

The interpreter prints:

```
step
step
3
```

The Python backend fails at runtime:

```
TypeError: lambda_8f2511d8f9c1736d_main_D_lambda.apply() takes 2 positional arguments but 3 were given
```

The cause is how the compiler backends represent a lambda of type
`A => B receives p`. The phase `LowerContextParams` passes the context as a
hidden trailing parameter `__ctx`, so `twice` calls `f` as `f(n, __ctx)`. The
lambda `g` has type `Int => Int` and takes no `__ctx`. Python rejects the
extra argument.

At first sight this is an implementation bug, and it is _categorically wrong_
to fix an implementation bug by changing the language semantics.
[Semantic lucidity](../language/design-principles.md#_6-semantic-lucidity)
demands semantics that do not depend on the platform.

It is not hard to imagine two fixes to save the old subtyping rule:

1. Make every lambda accept a `__ctx` parameter.
2. Insert an adapter lambda that accepts `__ctx` where the types differ.

The next section explains why this JIP rejects both.

## Alternatives

### Why not make every lambda accept `__ctx`?

The design works until a Jo lambda meets Python code. Python higher-order
functions such as `map` and `sorted` call a lambda with a single argument. A
Jo lambda that expects `__ctx` fails there with an arity mismatch.

::: info A possible hack in Python
A possible hack in Python is to represent a Jo lambda value as an instance of a
class with `apply` method. The class is augmented with a `__call__` method if
the Jo lambda type does not take context parameters.

We do not pursue this approach for two reasons. First, it does not work for
other language backends. Second, it is impossible to give a valid type to a
native Python lambda and call it correctly from Jo.
:::

Interoperability thus costs us the old subtyping rule. The real question is
whether that price is too high. To answer it, we need to measure the price.

The first part is the integrity, or beauty, of the rules. But if the beauty
lives only in the minds of language designers, and seldom affects programmers
or LLMs, it is largely irrelevant from a teleological point of view.

The second part is how the rule affects programmers. The answer: marginally.
Under the typing rule for lambdas, a lambda gets the correct type
automatically when the expected type is known. That covers most uses of
higher-order functions.

The problem is likely to appear for library or framework authors who need to
adapt a variable `f` of type `A => B` to `A => B receives p`. That is a rare and
advanced usage, and they make it work by writing `(x: A) => f x`. This follows
[Alan Kay's rule](../language/design-principles.md#_7-alan-kays-rule):

> Simple things should be simple, complex things should be possible.

A critical reader may ask: why not expand `f` to `(x: A) => f x`
automatically when the types differ? That depends on whether the two types are
subtypes. If they are not, as this JIP proposes, the compiler should not
expand, for two reasons:

1. An advanced use case need not be made simple with implicit conversion.
   [Explicitness](../language/design-principles.md#_4-explicitness-over-implicitness)
   is better.
2. Automatic expansion creates the illusion that the types are subtypes.

If they are subtypes, the automatic expansion becomes the second alternative.

### Why not adapt the mismatch in compiler backends?

This approach is known as _coercion semantics for subtyping_. The type checker
admits the subtyping, and the compiler backends insert adapters to bridge the
runtime difference. The idea is sound, but its engineering cost is high.

First, adaptation must recurse into higher-order types such as
`(Int => Int) => Int` versus `(Int => Int receives stdout) => Int`. Real code
is seldom so nested, but the compiler must handle even the craziest cases correctly,
because the rule is part of the language semantics.

Second, interfaces need bridge methods:

```jo
type Step = Int => Int receives stdout

interface Maker
  def make(n: Int): Step
end

class Adder
  def make(n: Int): Int => Int = x => x + n
  view Maker
end
```

At runtime, the lambda that `Adder.make` returns does not have the arity the
interface expects. The compiler must insert a bridge method:

```jo
class Adder
  def make$bridge(n: Int): Step = x => make(n)(x)
  def make(n: Int): Int => Int = x => x + n
  view Maker
end
```

It must then record `make$bridge`, not `make`, as the implementation of
`Maker.make`. Bridge methods are an implementation detail, but they add a
second source of bridges besides the boxing and unboxing of primitive values
in the native backends.

These challenges can be overcome in principle. The question is whether the gain
justifies them. Given the marginal gain in usability described above,
[engineering simplicity](../language/design-principles.md#_8-engineering-simplicity)
wins:

> The price of reliability is the pursuit of the utmost simplicity.
> — Tony Hoare, The Emperor's Old Clothes

## Rebuttals

### It will be a problem for effect polymorphism in the future

In the future, if Jo adds support for polymorphism over context parameters, the
current design seems to pose a problem. An imaginary use case of effect
polymorphism is the following:

```jo
class List[T]
  def map[S](f: T => S receives 'E): List[S] receives 'E = ...
end
```

In the above, in `receives 'E`, the context parameters for the parameter `f`
is unknown. With the current design, we have to interpret `'E` as non-empty.
It means that effect polymorphism cannot quantify over the empty case.

First, the design of Jo intentionally avoids adding effect polymorphism: all
context parameters can be captured in lambdas, thus there is no need for the
complex feature.

Second, if such a feature is added, it can still work with `A => B` by
instantiating `'E` to an intrinsic context parameter `param stoic: Unit`. Note
it's unlikely we will change the signature of `List.map` to make it
effect-polymorphic: it's already polymorhpic via capturing.

### It is inconsistent with method subtyping

Currently, Jo allows a class method with no context parameters to implement
an interface method with context parameters:

```jo
param color: Bool

interface Logger
  def log(msg: String): Unit receives color
end

class NullLogger
  def log(msg: String): Unit = pass
  view Logger
end
```

In the code above, the method `NullLogger.log` does not take any context
parameters, while the method it implements take the parameter `color`.
The code is accepted by the type checker and the backends always add a parameter
`__ctx` to the implementation method if the abstract method receives context
parameters. Direct method calls of `NullLogger.log` will supply an empty context
object if none is available.

The subtyping for method types are indeed different from lambda types here.  The
difference is justified in the common need for lambda types like `A => B` to be
interoperable with the Python world.

Meanwhile, lambda types and method types are different categories, used in
different scenarios. There is no compelling reason for them to be consistent.
Even if there are, the difference is almost invisible to programmers, thus it
does not matter.

## Compatibility

The change affects only type checking; the SAST format stays the same. A
library that relies on the old rule must release a new version that wraps
such lambdas, as in `(x: A) => f x`.

## Implementation

TODO

## Related documentation

- [Lambda Types](../language/types/lambda-types.md), for the subtyping rules
- [Context Parameters](../language/definitions/context-parameters.md), for
  `receives`
- [Design Principles](../language/design-principles.md)
