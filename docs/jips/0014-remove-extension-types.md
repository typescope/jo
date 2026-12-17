---
author: Fengyun Liu
status: Accepted
created: 2026-12-17
title: Removing extensions and extension types
---

# JIP 0014 — Removing Extensions and Extension Types

<JipMeta />

## Summary

This JIP proposes to remove the general support extensions and extension types.
In contrast, we only allow extension methods for union types and abstract named
types defined in their companion sections.

As a result, the following design invariant holds:

> There is a single place to define dot-selected members for a type.

As a consequence, it is impossible to define dot-selected members for an
existing type in a different library or application. This is an intentional
design choice.

## The pros and cons of dot-selection syntax



## Compatibility


## Implementation

Implemented in [#249](https://github.com/typescope/jo/pull/249).
