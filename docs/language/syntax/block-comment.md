# Block Comments

Block comments are delimited by `//[` and `//]`:

```jo
//[ Compute factorial of `n`
  !
  ! `n` must not be negative.
//]
def fact(n: Int): Int = if n == 0 then 1 else n * fact(n - 1)
```

It's Jo's convention to use `!` for document comments.

## Syntax

```ebnf
block_comment    = opening_delimiter content* closing_delimiter
opening_delimiter = "/" "/" {"/"} "["
closing_delimiter = "/" "/" {"/"} "]"   (same slash count as opening)
content          = <any character except a matching closing delimiter>
```

The opening and closing delimiter must have the same number of slashes (minimum 2).
There must be no space between the slashes and the bracket.

## Nesting

Use a higher slash count to nest comments:

```jo
///[
  Outer comment
  //[ Inner comment //]
  Still in outer comment
///]
```

Only `///]` closes the outer comment. The inner `//[...//]` is treated as content.

## Rules

1. Opening and closing delimiters must have the same slash count.
2. Minimum two slashes (`//[`). A single `/[` is not valid.
3. No space between slashes and bracket.
4. An unclosed block comment is a compile-time error.
