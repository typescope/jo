---
author: Fengyun Liu
status: Accepted
created: 2026-12-09
title: Lambda Subtyping
---

# JIP 0013 — Lambda Subtyping

<JipMeta />

## Summary

This JIP proposes changing subtyping for lambda types. Currently, the subtyping
rule goes as follows:


           C <: A       B <: D     p_s is subset of q_s
    ------------------------------------------------------------------
          A => B receives p_s   <:   C => D receives q_s

The type `A => B` is a short-hand for `A => B receives none`, that is, the
receives set is empty.

This proposal removes the subtyping relationship between lambdas with no
receives and lambda with receives. More concretely, we introduce two separate
rules:

                        C <: A       B <: D
    ------------------------------------------------------------------ S-Lambda1
                        A => B   <:   C => D

       C <: A       B <: D     {p1, ...} is subset of {q1, ...}
    ------------------------------------------------------------------ S-Lambda2
        A => B receives p1, ...   <:   C => D receives q2, ...


Programmers will be supprised by this subtyping rule and theoreticians will mock
at it. Hopefully, this JIP changes their minds, if it does the job well.

## Motivation

In an idealized world, we will not need to deal with the subtlety. In fact, the
current subtyping rule works well in the SAST interpreter which serves as
reference implementaiton of the language semantics.

The problem comes with particular platforms, e.g.  Python. Look at the following
code example:

```jo
def twice(f: (Int => Int receives IO.stdout), n: Int): Int = f(f(n))

def main =
  val g = (x: Int) =>
      println "step"
      x + 1

   println twice(g, 1)
```

The code works well with the reference implementation:

```
step
step
3
```

However, it throwns a runtime error for Python backend:

```
TypeError: lambda_8f2511d8f9c1736d_main_D_lambda.apply() takes 2 positional arguments but 3 were given
```

The cause of the problem is rooted in how to represent a lambda of the type `A
=> B receives p`. The currently implementation supply context parameters as
an additional parameter `__ctx`. Therefore, in the code above, when the lambda
value `f` is called in `twice`, it is called with `f(n, __ctx)`.

However, the function `g` defined in `main` has the type `Int => Int`, which
does not take an additional `__ctx` parameter in the current implementation. The
arity mismatch leads to the runtime exception in Python.

Prima facie, it seems it is just an implementation bug, it is _categorically
wrong_ to fix an implementation bug by changing language semantics!

It is easy to raise the following questions:

> **Q1: Why not make all lambdas accept an additional `__ctx` parameter?**

If that it a little aggressive, an optimized design seems possible:

> **Q2: Why not adapt the runtime mismatch by inserting a lambda that takes __ctx when necessary?**

The next section is goes to justify that neither are good choices.

## Alternatives and Responses

### Q1: Make all lambdas accept an additional parameter

This design would indeed work except for interoperating with Python code: how to
pass a lambda to a Python higher-order function such as `map` and `sorted`?

The real question here is: whether it is too high a price to pay for
interoperability?
To answer that question, we need to measure exactly what is the price.

One is about integrity or beauty of the rules. But if the beauty is only in the
mind of language designers, and seldom affects programmers or LLMs, it is
largely irrelevant from a teleological point of view.

The real question is, how programmers are affected by the rule? The answer is
marginal. The reason is that given the current typing rule for lambdas, when the
expected type is known, it always gets the correct type automatically. That
covers most use cases of higher-order functions.

The problem is likely to appear for library or framework authors who need to
adapt a variable `f` of type `A => B` to `A => B receives p`. That is a rare and
advanced usage, and they make it work by writing `(x: A) => f x`.

The principle of Alan Kay's rule applies here:

> Simple things should be simple, complex things should be possible.

The critical reader might have another idea:

> Why not automatically do the expansion when there is a mismatch?

The answer to the question depends on whether we accept subtying of the two
types or not. If we reject subtyping, i.e., accept the current proposal, then
the reason to not do the auto-expansion are the following:

1. Do not make an advanced use case simple. Prefer explicitness.
2. It will create the illustion that they are subtypes, which is misleading.

If we accept subtyping, i.e., reject the current proposal, that leads us to the
second question.

### Q2: Adapt runtime mismatch with lambdas

This line of thought has a name _coercion semantics for subtyping_. The idea is
that in type checking we admit the subtyping relationship, but in semantic
implementation, we insert adapters to bridge the runtime difference.

The quick answer is: _a cool idea, but engineering complexity discourages it_.
To illustrate the complexity, let's look at two examples.

First, for a higher-order lambda types like `(Int => Int) => Int` and `(Int => Int receives stdout) => Int`,
the adaptation needs to go recursively. Even though real-world code are usually
simple, the compiler must handle the most crazy cases correctly because it's
part of language semantics.

Second, interfaces would require creating bridge methods as the following
example shows:

```
type Step = Int => Int receives stdout
interface Maker
  def make(n: Int): Step
end

class Adder
  def make(n: Int): Int => Int = x => x + n
  view Maker
end
```

In the class `Adder`, the arity of the result lambda at runtime does not conform
to the interface. The compiler has to insert a bridge method:

```
class Adder
  def make$bridge(n: Int): Step = x => make(n)(x)
  def make(n: Int): Int => Int = x => x + n
  view Maker
end
```

The compiler needs to update its internal representation to use `make$bridge`
as the implementation method of the interface method `Maker.make`.

While bridge methods seem to be an implementation detail, it does create another
case for bridge methods beyond that of boxing/unboxing of primitive values for
native backends.

While the engieering challenges are in principle overcomable, the question is
whether it's worth it? Given the marginal usability as discussed in previous
section, I think the principle of engineering simplicity wins here:

> The price of reliability is the pursuit of the utmost simplicity. — Tony Hoare, The Emperor’s Old Clothes

## Compatibility

This only changes type checking. SAST format remains the same. If existing
libraries depend on the subtyping rule, a new version of the library is
required.

## Implementation
