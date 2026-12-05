# Python Interoperability

Jo compiles to Python and provides a typed FFI library for calling Python libraries from Jo code. This guide covers the full interoperability API.

::: warning
**Python FFI must be explicitly enabled.** The FFI API (`py.*`) is only available when the compiler flag `--use-runtime-api python` is passed at compile time. Without it, any reference to `py.*` will fail to resolve.

**Do not enable FFI when compiling untrusted code.** `--use-runtime-api python` gives compiled code unrestricted access to the Python runtime: arbitrary file system operations, network access, subprocess execution, and dynamic code evaluation. Only compile trusted source with this flag enabled.
:::

## Overview

The Python FFI is built around a single escape-hatch type, `py.Dynamic`, which represents any Python object without a static type. From there, you progressively add type structure — either by casting to a Jo type, or by defining a typed wrapper interface.

All FFI primitives live in the `jo.py` namespace. As all names under `jo` are imported by default, users can directly use `py.XXX` without any importing when interoperability is enabled.

## Importing a Module

```jo
val math: py.Dynamic = py.module("math")
val os:   py.Dynamic = py.module("os")
```

`py.module` is the entry point for any Python library. The returned `py.Dynamic` gives access to all module-level attributes and functions.

The argument must be a string literal that names an importable module, such as `"math"` or `"os.path"`. The compiler rejects any other expression, because each `py.module` call becomes one `import` statement at the top of the generated file.

## Dynamic Member Access

`py.Dynamic` resolves member accesses that are not statically known at the call site. The typer rewrites these transparently:

| Jo syntax       | Python equivalent   | Underlying call              |
|-----------------|---------------------|------------------------------|
| `x.foo`         | `x.foo`             | `selectDynamic("foo")`       |
| `x.foo = v`     | `x.foo = v`         | `updateDynamic("foo", v)`    |
| `x.foo(...)`    | `x.foo(...)`        | `callDynamic("foo", ...)`    |
| `x[k]`          | `x[k]`              | `getDynamic(k)`              |
| `x[k] = v`      | `x[k] = v`          | `setDynamic(k, v)`           |

The Python backend recognizes these method calls on `py.Dynamic` and emits the
corresponding Python code.

The member name must be a **string literal** and a valid Python member identifier. This is enforced at compile time.

```jo
val math = py.module("math")

val pi: Float  = math.pi.asFloat          // attribute read
val e:  Float  = math.e.asFloat

val root: Float = math.sqrt(16.0).asFloat  // method call
val floor: Int  = math.floor(2.7).asInt
```

```jo
val os = py.module("os")

os.environ["MY_VAR"] = "hello"                 // item write
val v: String = os.environ["MY_VAR"].asString  // item read
```

## Calling Callable Objects

Use `py.call` when you already have a Python callable value and want to emit
Python call syntax directly:

```jo
val pathlib = py.module("pathlib")
val path: py.Dynamic = py.call(pathlib.Path, "/tmp")

val types = py.module("types")
val box: py.Dynamic = py.call(types.SimpleNamespace, value = 42)
```

`py.call(f, ...)` works for any Python callable object: functions, classes,
bound methods, lambdas, or instances with `__call__`.

It supports the same argument forms as other Python FFI calls:

```jo
val items: List[Any] = List("a", "b", "c")

py.call(someCallable, ..items, sep = "-")
```

## Type Conversion

### Unsafe cast

`cast[T]` reinterprets a `py.Dynamic` as a Jo type without any runtime conversion. The programmer asserts that the underlying Python value conforms to `T`. If the assertion is wrong, later operations on the result will fail at runtime.

```jo
val n: Int    = someValue.cast[Int]
val s: String = someValue.cast[String]
val b: Bool   = someValue.cast[Bool]
```

### Convenience cast shortcuts

`py.Dynamic` provides shorthand methods for primitive values:

```jo
val i: Int    = v.asInt
val l: Long   = v.asLong
val n: py.Integer = v.asInteger
val f: Float  = v.asFloat
val s: String = v.asString
val b: Bool   = v.asBool
```

Each shortcut checks that the value has exactly the corresponding Python type and aborts with a descriptive error if it does not. `asInt`, `asLong`, and `asInteger` require Python `int` and reject Python `bool` values even though Python treats `bool` as a subclass of `int`. The generic `cast[T]` remains an unchecked reinterpretation for typed wrappers and other advanced uses.

Python uses the same arbitrary-size `int` type for both Jo integer types. Callers must ensure that values passed to `asInt` are in [-2^31, 2^31 - 1], and values passed to `asLong` are in [-2^63, 2^63 - 1]. These accessors perform no range check or numeric conversion. Values outside the target range have undefined behavior. Use `asLong` to receive Python integers beyond the signed 32-bit range.

Use `asString` when you know the value is already a Python `str`. Use `toString` (see below) when you want a human-readable representation of an arbitrary value.

### Python conversions

Use `py.int`, `py.float`, and `py.bool` to convert values with Python's builtins.
These functions accept any Python object and perform conversions, while the
`asInt`, `asLong`, `asFloat`, and `asBool` accessors check the existing type.

```jo
val i: Int = py.int("42").asInt
val l: Long = py.int("9007199254740993").asLong
val f: Float = py.float("3.5")
val b: Bool = py.bool(py.list(1, 2))    // true: nonempty Python list
```

`py.int(value)` wraps the one-argument form of Python `int()`, including truncation
toward zero for floats. It returns `py.Integer` to preserve arbitrary-size Python
integers. Use `.asInt` or `.asLong` only when the result is in the corresponding
Jo range described above.

`py.float(value)` returns a Jo `Float`. `py.bool(value)` returns a Jo `Bool` using
Python truthiness: `None`, numeric zero, empty strings, and empty containers are
false. A nonempty string such as `"false"` is true.

Python exceptions from conversions propagate and can be caught with `py.try`:

```jo
match py.try(py.int("not a number"))
  case Ok(value) => println value
  case Err(e) => println e.typeName    // ValueError
```

### Arbitrary-size integers

`py.Integer` is a typed interface to Python's arbitrary-size `int`, with no
additional wrapper object. Create one with `py.int(value)`, or use
`value.asInteger` to check that a `py.Dynamic` is already exactly a Python `int`.
The interface and its methods are intrinsic: the Python backend emits operators,
`float(...)`, and `str(...)` directly, with no calls to Jo method implementations.

```jo
val n: py.Integer = py.int("18446744073709551616")
val wide: Long = 4294967296
println (n + 1)       // 18446744073709551617
println (n * wide)    // arbitrary-precision multiplication
println (n << 100)    // shifts have no fixed-width limit
```

Arithmetic, comparison, bitwise, and shift arguments use the duck type
`py.IntegerLike = py.Integer :- [py.intToInteger, py.longToInteger]`. This accepts
`py.Integer` directly and adapts Jo `Int` and `Long` using intrinsics that perform
no runtime conversion.

Numeric literals keep Jo's usual typing rules. For literals beyond the signed
32-bit range, use a `Long` binding as above or construct a `py.Integer` from a
string.

| Operation | Result | Python behavior |
|-----------|--------|-----------------|
| `+`, `-`, `*`, unary `-` | `py.Integer` | Arbitrary precision |
| `/` | `Float` | True division |
| `.floorDiv(...)` | `py.Integer` | Division rounded toward negative infinity |
| `%` | `py.Integer` | Remainder has the sign of the divisor |
| `<`, `>`, `<=`, `>=`, `==`, `!=` | `Bool` | Integer value comparison |
| `&`, `\|`, `^`, unary `~` | `py.Integer` | Unbounded two's-complement bitwise operations |
| `<<`, `>>` | `py.Integer` | Nonnegative shift counts, with no fixed-width limit |

For example, `py.int(-7).floorDiv(2)` is `-4`, and `py.int(-7) % 2` is `1`.
These follow Python's rules, which differ from Jo `Int` and `Long` division and
remainder. Division or remainder by zero raises Python `ZeroDivisionError`.
Negative shift counts raise `ValueError`. True division and `.toFloat` can raise
`OverflowError` for values too large to represent as a float. Catch these with
`py.try`.

`.asInt` and `.asLong` reinterpret the value within the signed ranges documented
above. Values outside those ranges have undefined behavior. `.toFloat` performs
Python float conversion, and `.toString` returns a decimal representation without
a fixed-width limit.

### String conversion

`py.Dynamic` implements `toString`, which calls Python's `str()` on the value. Because Jo uses `toString` as its standard string-conversion adapter, `py.Dynamic` works transparently in string concatenation and `println`:

```jo
val result: py.Dynamic = math.factorial(10)
println("10! = " + result)       // calls str() automatically
println result                    // works directly
```

### Wrapping a Jo value

`py.dynamic(v)` converts any Jo value back to `py.Dynamic` for dynamic access. This is useful when you have a typed value but need to call a method that isn't in its interface:

```jo
val lst: py.List = py.list(1, 2, 3)
py.dynamic(lst).reverse()   // reverse() not in py.List, call dynamically
```

## Calling Conventions

### Keyword arguments

Use named argument syntax to pass Python keyword arguments at the call site:

```jo
val re = py.module("re")
val pat = re.compile("[a-z]+", flags = re.IGNORECASE)
```

Named arguments are forwarded to Python as keyword arguments. The name must be a valid Python identifier.

When the Python parameter name is a Jo keyword (e.g. `end`, `type`, `class`) and cannot be written with named argument syntax, use `namedArg` from `jo.compile`:

```jo
import jo.compile.namedArg

py.dynamic(obj).write(value, namedArg("end", ""))
```

For typed wrappers, use `@py.keyword("rename")` on the parameter type instead — no adapter body needed.

### Splicing a list as `*args`

When the arguments are known individually, pass them directly — no splicing needed:

```jo
val path: py.Dynamic = py.module("os").path
path.join("usr", "local", "bin")   // "usr/local/bin"
```

When the arguments are held in a list at runtime, use Jo's native splice syntax `..xs` to expand them as positional arguments:

```jo
def join(root: String, parts: List[String]): String =
  path.join(root, ..parts).asString
```

### Keyword arguments

Pass keyword arguments directly with named argument syntax:

```jo
f.open(encoding = "utf-8", errors = "strict")
```

`**dict` spreading is intentionally not supported. It is not needed in typed interop: when calling a known Python API, the argument names are always known at the call site, so named argument syntax covers most use cases. Spreading an opaque runtime dict would undermine the interop contract.

## None Handling

`py.none` is Python's `None` value. Test for it with `py.isNone` or the `isNone` method on `py.Dynamic`:

```jo
val result: py.Dynamic = mapping.get("missing_key")

if result.isNone then
  println "not found"
else
  println("found: " + result)
```

`py.isIdentical(a, b)` maps to Python's `is` operator — identity comparison, not equality:

```jo
// Equivalent to `result is None` in Python
if py.isIdentical(result, py.none) then ...
```

`py.isInstance(obj, cls)` maps to Python's `isinstance`:

```jo
val collections = py.module("collections.abc")
if py.isInstance(value, collections.Mapping) then ...
```

## Container Types

Jo provides typed interfaces for Python's three core container types.

### `py.List` — mutable sequence

```jo
val xs: py.List = py.list(1, 2, 3)

xs.append(4)
xs.insert(0, 0)
xs[1] = 9

val first: py.Dynamic = xs[0]
val size:  Int      = xs.size
val has3:  Bool     = xs.contains(3)

xs.appendAll(py.list(5, 6))
val popped: py.Dynamic = xs.pop()         // removes last element
val at1:    py.Dynamic = xs.pop(1)        // removes element at index 1
xs.clear()
```

Bracket syntax works directly on `py.List` via the `get`/`set` bridge:

```jo
xs[0] = 42
val v: py.Dynamic = xs[0]
```

### `py.Tuple` — immutable sequence

```jo
val t: py.Tuple = py.tuple("a", "b", "c")

val first: py.Dynamic = t[0]
val size:  Int      = t.size
```

### `py.Dict` — mutable mapping

```jo
val d: py.Dict = py.dict("x" ~ 1, "y" ~ 2)

d["z"] = 3
val v:    py.Dynamic = d["x"]
val miss: py.Dynamic = d.get("missing", "default")  // with fallback

val hasY: Bool = d.contains("y")
val size: Int  = d.size

val keys:   py.Dynamic = d.keys()
val values: py.Dynamic = d.values()
val items:  py.Dynamic = py.dynamic(d).items()   // items() not in py.Dict

d.update(py.dict("a" ~ 1))
val copy: py.Dict = d.copy()
val rm:   py.Dynamic = d.pop("x")
d.clear()
```

## Exception Handling

`py.try` wraps an expression in a Python `try/except` block and returns `Ok(result)` on success or `Err(error)` on a Python exception:

```jo
match py.try(py.open("settings.ini"))
  case Ok(f)  => f.close()
  case Err(e) => println("cannot open: " + e.message)
```

`py.try` cannot guard a missing module. The backend emits one `import` statement at the
top of the generated file for each `py.module` call, so a failed import stops the program
before any Jo code runs.

`py.Error` exposes three fields:

| Field | Description |
|-------|-------------|
| `e.message` | Exception message string (`str(e)`) |
| `e.typeName` | Python exception class name, e.g. `"ValueError"` |
| `e.traceback` | Full formatted traceback (equivalent to `traceback.format_exception`) |

```jo
match py.try(py.module("json").loads("[bad"))
  case Ok(v)  => println(v)
  case Err(e) =>
    println("type: " + e.typeName)
    println("msg:  " + e.message)
    println(e.traceback)
```

`py.try` is intrinsified — the argument is **not** evaluated eagerly. The compiler wraps the call site in a `try/except` block, so the expression itself is what's guarded.

## Iteration

`py.iter(obj)` wraps any Python iterable as a Jo `Iterator[py.Dynamic]`, so it works in
a `for` loop:

```jo
for entry in py.iter(py.module("os").scandir(".")) do
  println(entry.name)
```

`py.List` and `py.Dict` define `iterator` and can be used in `for` directly. A `py.Dict`
yields key and value pairs:

```jo
for x in py.list(1, 2, 3) do println x
for k ~ v in py.dict("a" ~ 1, "b" ~ 2) do println "\{k} = \{v}"
```

The iterator can also be driven by hand with `hasNext` and `next`:

```jo
val it = py.iter(collection)
while it.hasNext do
  val item = it.next
  // ... use item ...
end
```

The iterator detects exhaustion with a private sentinel object, so `None` can be a
legitimate item in the sequence.

## File I/O

`py.open` wraps Python's built-in `open`. The `mode` defaults to `"r"` and `encoding` defaults to Python's system encoding:

```jo
// Writing
val out = py.open("output.txt", "w")
out.write("hello\n")
out.close()

// Reading with system encoding
val f = py.open("data.txt")
val content: String = f.read().asString
f.close()

// Reading with explicit encoding
val g = py.open("data.txt", "r", "utf-8")
val text: String = g.read().asString
g.close()
```

## Debugging

`py.print` bypasses Jo's `stdout` capability and writes directly to a Python file handle. This makes it useful for debug output that should always appear regardless of the capability wiring:

```jo
val sys = py.module("sys")
py.print("debug: value = " + result, file = sys.stderr)
```

`py.input` reads a line from stdin:

```jo
val line: String = py.input()
```

## Utility Functions

```jo
py.str(value)           // Python str(value) → Jo String
py.len(obj)             // Python len(obj)   → Jo Int
py.contains(obj, value) // Python operator.contains(obj, value) → Bool
```

::: info
For anything not covered by the typed API — uncommon parameters, rarely-used builtins, or third-party libraries with non-standard conventions — drop down to the low-level mechanism: get the module with `py.module`, call methods dynamically via dot notation and named argument syntax, and cast results as needed.

```jo
// Example: calling open() with parameters not exposed by py.open
val f = py.module("builtins").open(
  "data.txt",
  mode = "r",
  encoding = "latin-1",
  errors = "replace",
  newline = "")
val content: String = f.read().asString
f.close()
```
:::

## Writing Typed Wrappers

Typed wrappers replace `py.Dynamic` with concrete Jo types at the boundary of a Python module. This gives callers static type checking, IDE completion, and self-documenting APIs — without any runtime overhead, since the Python backend still resolves calls dynamically.

**`@py.interop` is required on every typed wrapper interface.** It tells the Python backend to resolve all abstract method calls dynamically and enables the vararg conventions described below. Without it, `@py.property` and `@py.targetName` are rejected and vararg parameters are not unpacked.

There are two complementary techniques for wrapping a Python module.

### Interface cast — zero implementation

Declare an interface that matches the Python object's shape, then cast the module directly to it. No method bodies are needed: the Python backend resolves every call dynamically at runtime.

```jo
// file: platform.jo
@py.interop
interface PlatformApi
  def system(): String
  def machine(): String
  def node(): String
  def python_version(): String
end

def platform: PlatformApi = py.module("platform").cast[PlatformApi]
```

User code calls it like any Jo interface:

```jo
println(platform.system())   // e.g. "Linux"
println(platform.machine())  // e.g. "x86_64"
```

**Keyword-only arguments.** For parameters that are keyword-only in Python (defined after `*` in the Python signature), annotate the parameter type with `@py.keyword`. The backend then forwards the argument as a keyword argument regardless of whether the caller uses named or positional syntax — no concrete body needed:

```jo
@py.interop
interface Path
  def read_text(): String
  def write_text(data: String, encoding: Any @py.keyword): Int
end

// Both call styles emit: path.write_text(data, encoding="utf-8")
path.write_text(data, encoding = "utf-8")   // named
path.write_text(data, "utf-8")              // positional
```

When the keyword-only parameter has a sensible default, declare it on the Jo side. The backend forwards the synthesized default as a keyword argument too:

```jo
@py.interop
interface BuiltinsApi
  def sorted(iterable: Any, reverse: Bool @py.keyword = false): py.Dynamic
end

builtins.sorted(lst)                  // emits: sorted(lst, reverse=False)
builtins.sorted(lst, reverse = true)  // emits: sorted(lst, reverse=True)
```

**Renaming keyword arguments.** When the Python parameter name is also a Jo keyword (e.g. `end`, `type`, `class`), it cannot be used as the Jo parameter name directly. Pass the Python name to `@py.keyword` and give the parameter a valid Jo name:

```jo
@py.interop
interface TextIOWrapper
  def writeLine(value: Any, suffix: String @py.keyword("end") = "\n"): Unit
end

// emits: wrapper.writeLine("hello", end="\n")
wrapper.writeLine("hello")

// emits: wrapper.writeLine("hello", end="")
wrapper.writeLine("hello", suffix = "")
```

**Positional-only parameters.** Some Python methods reject keyword arguments entirely (e.g. `list.pop()`). Annotate the parameter type with `@py.positional` so the Python backend strips any named-argument key and always forwards the value positionally:

```jo
@py.interop
interface MyList
  // emits: lst.pop(-1), never lst.pop(i=-1)
  def pop(i: Int @py.positional = -1): py.Dynamic
end
```

### Wrapper annotations

For typed wrappers, the Python backend provides two annotations to cover the most common naming mismatches without requiring a handwritten adapter body.

**`@py.targetName("...")`.** Use this when the Jo-facing member name differs from the Python member name. This is especially useful when the Python name is a Jo keyword:

```jo
@py.interop
interface PromiseLike
  @py.targetName("then")
  def andThen(onFulfilled: Any): PromiseLike
end
```

The backend lowers `andThen(...)` to a call to the Python member `then(...)`.

**`@py.property`.** Use this on a parameterless wrapper member to force Python attribute access instead of a method call:

```jo
private def subprocessModule: py.Dynamic = py.module("subprocess")

@py.interop
interface CompletedProcess
  @py.property
  def returncode: Int

  @py.property
  def stdout: String

  @py.property
  def stderr: String
end

section subprocess
  def run(args: ..String): CompletedProcess =
    subprocessModule.run(
      py.list(..args),
      capture_output = true,
      text = true
    ).cast[CompletedProcess]
end
```

User code then uses it as follows:

```jo
val proc = subprocess.run("git", "log", "--oneline")
println(proc.stdout)
println(proc.returncode)
```

Without `@py.property`, the backend would attempt to call `returncode()` and `stdout()` as Python methods, which would raise `TypeError` at runtime.

`@py.property` and `@py.targetName` can be combined:

```jo
@py.interop
interface Path
  @py.property
  @py.targetName("parent")
  def parentPath: Path
end
```

This lowers `parentPath` to an attribute read of `parent`.

Property setters are intentionally unsupported. If a Python API requires attribute writes, use `py.Dynamic` explicitly so the mutation stays visible at the interop boundary.

### Vararg arguments

`@py.interop` interfaces support three calling conventions for vararg parameters. The convention is chosen by the element type of the vararg:

| Vararg type | Positional args | Splice `..xs` | Keyword `k=v` |
|-------------|:-----------:|:-----------:|:-----------:|
| `..T` | ✓ | ✓ | ✗ |
| `..Mixed[T]` | ✓ | ✓ | ✓ |
| `..Named[T]` | ✗ | ✗ | ✓ |

**`..T` — positional varargs.** Use when the Python function accepts only positional `*args`. Individual values and splices are both supported:

```jo
@py.interop
interface Path
  def joinpath(segments: ..String): Path
end

path.joinpath("a", "b", "c")    // emits: path.joinpath("a", "b", "c")
path.joinpath(..segs)            // emits: path.joinpath(*segs)
```

**`..Mixed[T]` — positional, splice, and keyword.** Use when the Python function accepts both `*args` and `**kwargs`. Import `jo.compile.Mixed` to use this type:

```jo
import jo.compile.Mixed

@py.interop
interface BuiltinsMod
  def print(args: ..Mixed[Any]): Unit
end

// emits: print("hello", "world", sep="|")
bm.print("hello", "world", sep = "|")

// emits: print(*words)
bm.print(..words)
```

**`..Named[T]` — keyword-only.** Use when the Python function accepts only `**kwargs`. Import `jo.compile.Named` to use this type:

```jo
import jo.compile.Named

@py.interop
interface BuiltinsDict
  def dict(opts: ..Named[Any]): py.Dynamic
end

bd.dict(x = 1, y = 2)    // emits: dict(x=1, y=2)
```
