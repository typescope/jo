# Union Definitions

A `union` definition is a sum type: a type whose values are drawn from a fixed set of
named alternatives (branches), each optionally carrying associated data.

## Syntax

```ebnf
union_def = "union" ident [tparams] "=" branch {"|" branch} [methods] ["end"]
branch    = ident [param_section]
methods   = {method_def}
```

## Desugaring

A `union` desugars into a union type alias and a class (or object) per branch.
The union's visibility modifier (`private` or `private[Scope]`) also applies to
each branch and its generated factory function and pattern.

**Parameterless branch** → object:

```jo
union Color = Red | Green | Blue
// desugars to:
type Color = Red | Green | Blue
object Red
object Green
object Blue
```

**Branch with parameters** → class with parameters:

```jo
union Option[T] = Some(value: T) | None
// desugars to:
type Option[T] = Some[T] | None
class Some[T](value: T)   // + factory function + pattern
object None
```

Each branch receives only the type parameters it references in its own parameter list.
Unused type parameters are dropped:

```jo
union Either[A, B] = Left(value: A) | Right(value: B)
// desugars to:
class Left[A](value: A)   // no B
class Right[B](value: B)  // no A
```

## Methods

A union definition has no body. Define methods of a union as receiver functions
in its [companion section](section-definitions.md#companion-sections): the
section with the same name, in the same scope.

```jo
union Option[T] = Some(value: T) | None

section Option
  def [T](opt: Option[T]) getOrElse(default: T): T =
    match opt
      case Some(v) => v
      case None => default

  // Functions without a receiver are called by qualified name: Option.from(42)
  def from[T](value: T): Option[T] = Some(value)
end

val opt: Option[Int] = Some(1)
opt.getOrElse(0)
```

## Pattern Matching

Each branch generates a pattern used for destructuring in `match` expressions. The
compiler checks exhaustiveness. See [Patterns](../patterns/overview.md).

```jo
def describe(opt: Option[Int]): String =
  match opt
    case Some(v) => "Value: " + v
    case None => "No value"
  end
```

## See Also

- [Patterns](../patterns/overview.md) — pattern matching syntax and exhaustiveness
- [Union Types](../types/union-types.md) — union types in the type system
