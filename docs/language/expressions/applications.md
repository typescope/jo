# Applications

Application expressions apply arguments to functions, types, or indexed structures.

## Word Juxtaposition

The most basic call form in Jo is word sequencing — writing a function and its arguments side by side without any punctuation:

```jo
add 1 2
gcd 10 15
println "hello"
```

Juxtaposition parses left-to-right. The number of arguments each function consumes is determined by its binding structure. See [Expression Syntax](../syntax/expression-syntax.md) for how word sequences are organized into application trees, including operator precedence and shape-based binding.

## Function Application

`word "(" [expr {"," expr}] ")"`

Call functions with arguments:

```jo
println("hello")
add(1, 2)
list.map(x => x * 2)

// Multiple arguments
max(10, 20)
connect(host, port, timeout)

// No arguments
getCurrentTime()
```

Jo also supports a phrase-level colon-call syntax for calls written directly as phrases.

## Colon Calls

Colon calls are call syntax introduced by `:` at phrase level.

### Inline Colon Calls

Inline colon calls are shallow:

```jo
println: 3 + 5
send: user, message
```

Inline arguments are regular expressions separated by commas.

Each inline argument is a closed expression (`expr`).

Nested colon calls are not allowed inline:

```jo
foo: bar: 1, 2, 3   // error
```

Use regular delimited calls instead:

```jo
foo: bar(1, 2), 3
```

### Multiline Colon Calls

Multiline colon calls open an indented argument block:

```jo
gcd:
  10
  15

send:
  to = "team@example.com"
  subject = "Status"
  body = "Done"
```

Each aligned item in the indented block is one argument, vertically aligned with its siblings. Each item is an open expression — a word sequence, lambda, nested colon call, dot chain, or open `if`/`match` form.

### Nested Multiline Colon Calls

Nesting is expressed only in multiline colon-call form:

```jo
gcd:
  a + b
  gcd:
    4
    10
```

This makes grouping explicit in layout instead of relying on implicit indentation hacks.

### Colon Calls in Dot Chains

Colon calls may also be used in dot chains:

```jo
fetch(...)
  .success: v => handle(v)
  .error: () => retry()
```

Each continued line starts with `.<name>:` and forms another colon call from
the result of the previous one. The arguments of each continued step may be
inline or multiline.

### Restrictions

Inline colon calls are not allowed in comma contexts, such as
parenthesis-call arguments, bracket arguments, or collection literals:

```jo
(foo: 1, 2)     // error
bar(foo: 1, 2)  // error
[foo: 1, 2]     // error
```

To pass an inline colon call as an argument, parenthesize it and write it after the function with a space:

```jo
bar (m.foo: 1, 2)  // ok
bar (foo: 1, 2)    // ok
```

## Named Arguments

Explicit calls also support named arguments:

```jo
Range(x, y, inclusive = true, step = 1)
connect(host, port, timeout = 30)
```

Named arguments may be reordered:

```jo
add(a = 1, c = 3, b = 2)
```

You can mix positional and named arguments, but positional arguments must come first:

```jo
add(1, c = 3)      // ok
add(c = 3, 1)      // error: positional argument after a named one
```

Named arguments also work with constructor calls:

```jo
new Greeting(name = "World", salute = "Hello")
```

- Supported in explicit call syntax `f(...)` / `new C(...)`
- Also supported in phrase-level colon calls such as:
  ```jo
  send: to = "team@example.com", subject = "Hello"

  send:
    to = "team@example.com"
    subject = "Hello"
  ```
- Not supported for lambda/function-value calls

### Named Arguments in Varargs

Named arguments are not allowed in a regular vararg call:

```jo
def sum(args: ..Int): Int = ...

sum(x = 1, y = 2)   // error: named arguments are not supported for varargs
```

When the vararg element type is `Mixed[T]` (from `jo.compile`), named arguments are permitted and each one is wrapped as `namedArg("name", value)` in the list. This lets backends such as Python inspect the name and emit keyword arguments:

```jo
import jo.compile.Mixed

def call(method: String, args: ..Mixed[Any]): Any = ...

call("open", "data.txt", mode = "r", encoding = "utf-8")
```

The same rule applies as for regular calls: positional arguments must come before named ones, and the same name may not appear twice:

```jo
call("open", mode = "r", "data.txt")    // error: positional after named
call("open", mode = "r", mode = "w")    // error: duplicate name
```

## Type Application

`word "[" type {"," type} "]"`

Apply type arguments to polymorphic functions:

```jo
identity[Int](42)
cast[String]

// Multiple type parameters
pair[String, Int](key, value)

// Nested type arguments
wrap[List[Int]](xs)
```

## Bracket Application

`word "[" expr {"," expr} "]"`

Access elements by index or key. Desugars to a `.get` call:

```jo
array[0]          // array.get(0)
map["key"]        // map.get("key")
matrix[i, j]      // matrix.get(i, j)

// With expressions
array[i + 1]
matrix[row * width + col]
```

### Disambiguation

The syntax `x[...]` is always parsed as bracket application. The compiler then
inspects the type of the receiver at the call site:

- **Polymorphic receiver** → type application. The arguments must be valid types.
  Providing an expression is an error.
- **Non-polymorphic receiver** → bracket application, desugared to `.get(...)`.

```jo
identity[Int](42)   // identity is polymorphic → type application
array[0]            // array is not polymorphic → array.get(0)
value.cast[String]  // cast is polymorphic → type application
map["key"]          // map is not polymorphic → map.get("key")
```

## Equality and Inequality

An infix `a != b` calls the operand type's `!=` method when one is defined.
Otherwise, when the operand type has an `==` method, `a != b` is typed as
`!(a == b)`. The equality is typed exactly as if `a == b` were written, and it
must return `Bool`. Only when the operand type has neither method is `!=`
looked up in scope like any other operator. A `!=` function in scope therefore
never replaces the `==` method of a type that has one.

An `Eq[T]` instance alone does not enable comparison of an unconstrained
`T`. Generic code using an equality instance calls `eq.equal(a, b)`
explicitly.

## See Also

- [Expression Forms](expression-forms.md) - Closed and open expression forms
- [Phrases](phrases.md) - What can appear in a block
- [Syntax Summary](../syntax/syntax-summary.md) - Complete grammar
