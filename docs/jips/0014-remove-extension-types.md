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

## The syntactic sugar for dot-selection

- dataflow reading order
- name resolution by type, no import
- protocol: duck type member adapters, auto member candidates, sequence, for

### Cons if unrestricted

- member conflict
- members defined elsewhere and magic scoping rules
-

## Compatibility


## Implementation

Implemented in [#249](https://github.com/typescope/jo/pull/249).
