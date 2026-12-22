# Calling C Libraries from Native Jo Programs

Status: design, not implemented. Revised after a review against the code.

This document designs how Jo programs compiled with the LLVM backend call C
functions, such as those of glibc, and link with C libraries. It follows the
FFI model of the Python platform: the escape hatch lives in a thin adapter
module, and the code above it is ordinary Jo.

## Goals

- Call C functions whose parameters and results are integers, `double`,
  `float` or pointers, including variadic ones like `snprintf`.
- Link with system and local C libraries and object files.
- Keep the memory rules of the LLVM backend unchanged and easy to state.
- Build native apps with the `jo` tool, not only with `jo compile --llvm`.

Not goals for now: structs passed by value, C globals, C++ libraries,
threads started by C code, generating bindings from C headers, platforms
other than Linux on x86-64 and AArch64.

## What Exists Today

The LLVM runtime already calls the C library, but only from inside the
runtime.

- `runtime/native/libc/LibC.jo` declares C functions as stubs in the
  namespace `jo.runtime.native.LibC`: `write`, `exit`, `calloc`, `free`,
  `getenv`, `snprintf` and a few others.
- `CodeGen.scala` turns a call of any def owned by `LibC` into a call of an
  external C function with the same name, and emits a `declare` for it.
  `snprintf` is the only variadic function, special-cased by name.
  `Allocations.scala` treats a C call as allocating no object, because
  every `LibC` def is `@intrinsic`. Its owner test after that never decides
  anything.
- Inside `jo compile --llvm`, `--use-runtime-api native` is rewritten to
  `--lib libs/runtime-llvm`, so user code can call the public `LibC`
  functions. Everywhere else, for example when the tool builds a library's
  SAST, `native` names the 32-bit runtime `libs/runtime-native`.
- User code cannot declare new C functions. An `@intrinsic` stub outside
  `LibC` makes the backend throw "Unknown intrinsic".
- Types map as follows: `Bool` to `i1`, `Byte` to `i8`, `Int` and `Char` to
  `i32`, `Long` to `i64`, `Float` to `double`, and everything else,
  including `Addr` and `String`, to `ptr`. No `zeroext` or `signext`
  attributes are emitted.
- `Addr` is a pointer into a GC buffer. Its operations (`readInt`,
  `writeInt`, `readByte`, `writeByte`, `readAddr`, `writeAddr`,
  `addAddr(Addr, Int)`, `nullAddr`, `isNull`, `sameRef`) are private to the
  runtime. There is no `readLong` or `readDouble`.
- A Jo `String` is a `Raw` object whose UTF-8 content lives in a separate
  buffer without a terminating NUL. The runtime has private helpers:
  `cString` copies a string into a NUL-terminated GC buffer, `copyCString`
  copies a C string into a GC buffer, and `StringOps.fromCString` wraps such
  a buffer as a `String`.
- clang is called with `-lm` hard-coded after the `.ll` file. There is no way
  to pass `-l`, `-L` or object files. The existing `--link-lib` names a Jo
  link library, not a C library.
- The `jo` tool knows the platforms `pure` and `python` only. It cannot build
  LLVM apps.
- The stack overflow handler shows that a top-level Jo function can be a C
  function pointer. Jo functions use the C calling convention, and a function
  without context parameters has no hidden parameter. Its address comes from
  a special-cased intrinsic.

## Memory Rules at the Boundary

The LLVM backend frees memory in regions (see `stack-lang/llvm/GC.md`).
Objects never move, so a Jo pointer stays valid as long as its object lives.
But a closing region frees the objects that do not escape it, the runtime
does not scan the stack or C memory, and a store done by C code bypasses the
write barrier. `stack-lang/llvm/DESIGN.md` already states the invariant:
foreign code never holds Jo pointers.

The interop keeps that invariant and adds its converse. The two rules for
programmers are:

> 1. A Jo object is visible to C only during one call, through `withBytes`,
>    and only for reading. C must not keep the pointer after the call.
> 2. A C pointer in Jo is a plain number. The GC never follows it and never
>    frees what it points to. Jo code frees C memory explicitly, with the
>    deallocator of the library that allocated it.

Neither rule changes regions or the barrier. A reviewer checks them by
reading the adapter module.

## Pointers

`c.Ptr` is a 64-bit number, not a GC pointer. It follows the recipe of
`jo.Bytes`: an abstract type whose operations are the extension members in
its companion section.

```jo
type Ptr

section Ptr
  def (p: Ptr) isNull: Bool
  def (p: Ptr) toLong: Long
  // and the other operations, see Data Across the Boundary
end
```

Jo has no opaque aliases, and an abstract type lowers to a GC pointer by
default, as `Bytes` does. So the backend recognizes the symbol `jo.c.Ptr` as a
primitive, the way it recognizes `Addr`:

- it is in the compiler's set of untagged types, and `llvmType` maps it to
  `i64`
- `Boxing.scala` boxes it in a `PtrBox` class with the layout of the `Long`
  box, and `EncodeClass.scala` tests for that class, so a type test
  `case x: Long` does not match a boxed pointer
- `cType` maps it to `ptr`, with `inttoptr` and `ptrtoint` at `c.extern`
  calls and in the read and write primitives

Because `llvmType` is `i64`, the GC side needs no other change. A field of
type `c.Ptr` is a plain number slot: the trace skips it, a store into it
needs no barrier, and returning it from a function that opens a region does
not touch the region. In a generic position, such as a `List[c.Ptr]`, it is
boxed in a `PtrBox`. So an adapter can keep handles in its objects:

```jo
class Db(handle: c.Ptr)
```

`c.Ptr` is distinct from the runtime's `Addr`, which points into GC buffers
and which the GC checks.

## 32-bit Floats

Jo's `Float` is 64 bits, C's `double`. C's `float` gets its own type,
`c.CFloat`, built the same way as `c.Ptr`:

```jo
type CFloat                                    // the 32 bits of a C float

section CFloat
  def fromFloat(x: Float): CFloat              // rounds to the nearest float
  def (x: CFloat) toFloat: Float               // exact
end
```

The backend recognizes `jo.c.CFloat` as a primitive:

- it is untagged, and `llvmType` maps it to `i32`, holding the bits of the
  `float`. Locals, fields and arrays treat it like an `Int`, so the GC needs
  no change.
- `Boxing.scala` boxes it in a `CFloatBox` with the layout of the `Int` box,
  and `EncodeClass.scala` tests for that class, so `case x: Int` does not
  match a boxed `CFloat`.
- `cType` maps it to `float`, with `bitcast` between `i32` and `float` at
  `c.extern` calls and in the read and write primitives.
- the two conversions are intrinsics: `fromFloat` is `fptrunc` then
  `bitcast`, `toFloat` is `bitcast` then `fpext`.

`CFloat` has no arithmetic and no `==`. Code converts to `Float`, computes,
and converts back. Keeping the type small leaves one place where precision
is lost, `fromFloat`, which the reader can see.

```jo
@c.extern("sqrtf")
def sqrtf(x: c.CFloat): c.CFloat receives none = ...

val r = sqrtf(c.CFloat.fromFloat(2.0)).toFloat
```

## Declaring a C Function

A native FFI module declares a C function with the annotation `c.extern`:

```jo
namespace sqlite

import jo.c

@c.extern("sqlite3_open")
def open(path: c.Ptr, db: c.Ptr): Int receives none = ...

@c.extern("sqlite3_close")
def close(db: c.Ptr): Int receives none = ...

@c.extern
def strlen(s: c.Ptr): Long receives none = ...
```

- The annotation is `annotation extern(name: String = "")`. An empty name
  means the Jo name.
- The body is a stub. The backend does not compile it. A call compiles to a
  direct call of the C symbol, and the backend emits one `declare` per
  symbol.
- The function must be top-level and declare `receives none`, so that no
  context parameter is appended.
- Two declarations of the same C symbol must lower to the same LLVM
  signature, including `noreturn`. A mismatch is a compile error. Today the
  first declaration wins silently.

### Variadic functions

A variadic C function is declared once per signature it is called with. The
annotation `c.variadic(fixed)` gives the number of fixed parameters:

```jo
@c.extern("snprintf") @c.variadic(3)
def snprintfDouble(buf: c.Ptr, size: Long, format: c.Ptr, x: Float): Int receives none = ...

@c.extern("snprintf") @c.variadic(3)
def snprintfLong(buf: c.Ptr, size: Long, format: c.Ptr, x: Long): Int receives none = ...
```

The backend declares the fixed parameters followed by `...`, and passes the
other parameters as variadic arguments after the C default promotions:
`Bool` and `Byte` zero-extend to `int`. C promotes a variadic `float` to
`double`, so a variadic parameter of type `c.CFloat` is an error: pass
`x.toFloat` as a `Float`. Declarations of the same variadic
symbol must agree on the fixed parameters, the result and `noreturn`, and a
symbol cannot be declared both variadic and not. This generalizes what
`snprintf` does today.

### Where `c.extern` is visible

The annotations and the whole namespace `jo.c` live in `libs/runtime-llvm`,
like `jo.py` lives in the Python runtime library. Only a module compiled with
the C runtime API sees them, so code for other backends cannot name them, and
platform contagion keeps other backends from linking such modules. The type
checker needs no knowledge of the backend.

The runtime API gets its own name, `--use-runtime-api c`, mapped to
`libs/runtime-llvm` in `Config.runtimeApiPath`. That fixes the clash with
`native`, which names the 32-bit runtime outside `--llvm`. The LLVM
`Compiler.scala` accepts `c`, which it rejects today like every runtime API
but `native`, and loads the runtime once, as a library, when `c` is given.

## Types

The mapping is fixed. A parameter or result of a `c.extern` function may use
only these types:

| Jo type | C type | Parameter | Result |
|---|---|---|---|
| `Bool` | `bool` | `i1 zeroext` | `i8`, then `!= 0` |
| `Byte` | `uint8_t`, `unsigned char` | `i8 zeroext` | `i8` |
| `Int` | `int`, `int32_t` | `i32` | `i32` |
| `Long` | `long`, `int64_t`, `size_t`, `ssize_t` | `i64` | `i64` |
| `Float` | `double` | `double` | `double` |
| `c.CFloat` | `float` | `float` | `float` |
| `c.Ptr` | any pointer | `ptr` | `ptr` |
| `Unit` | `void` (result only) | | `void` |
| `Bottom` | a `noreturn` function (result only) | | `void`, then `unreachable` |

The rule behind the attributes: the side that produces a narrow value
extends it. A Jo caller extends `bool` and `uint8_t` arguments, which is
correct on x86-64 and redundant but harmless on AArch64 Linux, where the
callee extends. Jo assumes nothing about the upper bits of a narrow result,
so a `bool` result is read as `i8` and compared with 0.
No `signext` is emitted for `int`, as clang does on both targets.

Any other type, such as `String`, `Array` or a class, is an error at the
declaration. Converting is explicit, see the next section. Every place where
a Jo value turns into a C value is a call the reader can see.

Unsupported C types, for now: `char` (signed on x86-64, unsigned on
AArch64), `signed char`, `short`, `unsigned short`, `int8_t`, `int16_t`.
Unsigned types of 32 and 64 bits use `Int` and `Long` with the same bits.
Code that needs the unsigned value converts it explicitly.

## Data Across the Boundary

The namespace `jo.c` provides what an adapter needs.

Pointers. The operations are extension members of `Ptr` (see
[Pointers](#pointers)), so `p.isNull` and `p.readInt(0)` are member calls and
`p != q` works:

```jo
type Ptr                                       // a 64-bit number

section Ptr
  def (p: Ptr) == (q: Ptr): Bool
  def (p: Ptr) isNull: Bool
  def (p: Ptr) + (offset: Long): Ptr
  def (p: Ptr) toLong: Long
  // reads and writes at a byte offset
  def (p: Ptr) readByte(offset: Long): Byte
  def (p: Ptr) readInt(offset: Long): Int
  def (p: Ptr) readLong(offset: Long): Long
  def (p: Ptr) readFloat(offset: Long): Float
  def (p: Ptr) readCFloat(offset: Long): CFloat
  def (p: Ptr) readPtr(offset: Long): Ptr
  // and the matching write* operations
end

def null: Ptr
def fromLong(n: Long): Ptr                     // for constants like (void*)-1
```

C memory. Both allocation functions abort when the allocation fails, and
allocate at least one byte, since `malloc(0)` may return null:

```jo
def malloc(size: Long): Ptr
def calloc(count: Long, size: Long): Ptr
def free(p: Ptr): Unit
```

Out-parameters, like the `sqlite3 **` of `sqlite3_open`:

```jo
def withSlot[T](f: Ptr => T): T    // an 8-byte C slot, zeroed, freed after f
```

```jo
val db = c.withSlot: slot =>
  c.withCString: path, p =>
    if open(p, slot) != 0 then abort "cannot open"
  slot.readPtr(0)
```

Strings, always copied:

```jo
def withCString[T](s: String, f: Ptr => T): T   // NUL-terminated C copy, freed after f
def toCString(s: String): Ptr                   // malloc'd copy, the caller frees it
def fromCString(p: Ptr): String                 // copies the bytes up to the NUL
def fromBytes(p: Ptr, size: Long): String       // copies size bytes
```

`withCString` and `toCString` abort when the string contains U+0000, which
C would read as its end. `fromCString` and `fromBytes` abort on a null
pointer. The runtime assumes valid UTF-8 in every `String`, so they replace
each invalid sequence with U+FFFD, one replacement per maximal invalid
subsequence as the Unicode standard recommends. C strings such as file names
and messages in a locale encoding often hold such bytes, and aborting would
make them unreadable. Use `copyBytes` to keep the exact bytes. Neither
function frees `p`: whether the caller frees a string returned by C depends
on the library. For example `sqlite3_errmsg` returns a string owned by
sqlite, while `sqlite3_mprintf` returns one the caller frees with
`sqlite3_free`.

Byte buffers:

```jo
def withBytes[T](b: Bytes, f: Ptr => T): T   // the data of b, read-only, valid inside f
def copyBytes(p: Ptr, size: Long): Bytes
```

`withBytes` passes a pointer to the data of `b` without copying. `b` was
allocated before `withBytes` was called, and regions close in reverse order,
so `b` lives during `f`. Objects never move, so the pointer stays valid.
`Bytes` is immutable, so C may only read the bytes. Output goes through C
memory: `malloc`, the C call, `copyBytes`, `free`.

`errno`:

```jo
def errno(): Int
```

It hides the difference between glibc's `__errno_location` and other C
libraries. Read it right after the failing call, before anything that may
allocate, because the region code calls `calloc` and `free`. Read it in the
same function as the call: a function that opens a region frees memory when
it returns.

Structs are reached through a pointer and the offsets of their fields. The
adapter writes the offsets as constants and checks them against the C header
in a test, compiled with a small C program. Constants from C macros are
copied the same way.

## Callbacks

Some C APIs take a function pointer, like `qsort` or `sqlite3_exec`. The
first version supports lambdas that capture nothing:

```jo
def compareInts(a: c.Ptr, b: c.Ptr): Int receives none =
  val x = a.readInt(0)
  val y = b.readInt(0)
  if x < y then -1 else if x > y then 1 else 0

qsort(base, n, 4, c.funPtr((a: c.Ptr, b: c.Ptr) => compareInts(a, b)))
```

- `c.funPtr` is declared as `def funPtr[F](f: F): Ptr`. Jo does not turn
  the name of a function into a value, so the argument is a lambda literal.
  The backend requires that the lambda capture nothing and that its
  parameter and result types all be in the table above. Any other argument
  is a compile error. The type checker needs no change.
- The backend compiles the lambda's body into a C entry and returns its
  address as a `c.Ptr`. The entry has C results: `void` for `Unit`, and
  `zeroext` on a `Bool` or `Byte` result. It assumes nothing about the upper
  bits of narrow parameters. A function the body calls, like `compareInts`,
  keeps its Jo signature, so direct Jo calls of it do not change.
- The callback must run synchronously, on the thread that made the call,
  before the call returns. The runtime is single-threaded. The regions of the
  callback open above those of the caller and close before the C call
  returns. Jo has no exceptions, and `abort` exits the process, so a callback
  always returns to C.
- A `c.extern` call never passes a result level, so a callback allocates its
  result in its own region, as for any indirect call.
- C can keep a function pointer and call it later, from another C call, as
  `sqlite3_create_function` and `atexit` do. So which C call runs Jo code
  cannot be decided at the call. The rule is global instead: if the program
  takes any `c.funPtr`, every `c.extern` call counts as an indirect call in
  `Allocations.scala`. Otherwise a C call allocates no Jo object.
- A callback that C calls from a signal handler or another thread is not
  supported.

Closures need a trampoline that takes a user-data pointer. They come later,
when an adapter needs them.

## Linking

`jo compile --llvm` gains three options:

| Option | Meaning |
|---|---|
| `--c-lib <name>` | Link the C library `name`, like `-lname`. Repeatable. |
| `--c-lib-path <dir>` | Search `dir` for libraries, like `-L`, and add it to the run-time search path, like `-Wl,-rpath,dir`. Repeatable. |
| `--c-object <file>` | Link an object file or static archive. Repeatable. |

They follow the `.ll` file on the clang command line, in the order given, and
`-lm` stays implicit. A library found through `--c-lib-path` is also found
at run time, because of the rpath. Moving the executable to another machine
needs the library there too, at the same path or a system path.

## The Native Platform in the Tool

Building native apps with `jo build` needs more than a new platform value.

- `Platform` and `Target` gain `native`. `Target` today has one `flag`, used
  both as the compile flag and as the runtime-API name. Native needs
  `--llvm` as the compile flag, `c` as the runtime-API name, no output
  extension and no interpreter: the output runs directly.
- `enable-ffi = true` on a native module adds `--use-runtime-api c`.
- The checks of app platforms and of `enable-ffi` in `BuildSpec.scala` reject
  only `pure`, so they accept `native`. Their error messages name `python` as
  the only choice and must name `native` too.
- `checkFFIDeps` forbids a module without FFI to depend check-visibly on a
  module with FFI. So ordinary Jo code reaches an adapter the same way it does
  on Python: through an API module of `defer def`s, implemented by the
  adapter and wired with `links`, as `docs/usage/guides/ffi.md` describes.

The API module declares what the app uses, in plain Jo types. It cannot name
`c.Ptr`, so a handle crosses as a `Long`:

```jo
namespace sqliteapi

class Db(handle: Long)

defer def open(path: String): Db
defer def close(db: Db): Unit
```

The adapter implements it with the C declarations:

```jo
namespace sqliteadapter

import jo.c
import sqliteapi.Db

def open(path: String): Db =
  val handle = c.withSlot: slot =>
    c.withCString: path, p =>
      if sqlite.open(p, slot) != 0 then abort "cannot open"
    slot.readPtr(0)
  Db(handle.toLong)

def close(db: Db): Unit =
  val _ = sqlite.close(c.fromLong db.handle)
```

```toml
[module.sqlite-api]
kind = "lib"
src = ["api/"]

[module.sqlite]
kind = "lib"
src = ["adapter/"]
platform = "native"
enable-ffi = true
modules = ["sqlite-api"]
c-libs = ["sqlite3"]

[module.app]
kind = "app"
src = ["app/"]
platform = "native"
modules = ["sqlite-api", { id = "sqlite", link = true }]
links = [
  { from = "sqliteapi.open", to = "sqliteadapter.open" },
  { from = "sqliteapi.close", to = "sqliteadapter.close" },
]
```

- `c-libs`, `c-lib-paths` and `c-objects` spread to every app that depends on
  the module, including through `link = true` dependencies, the same way
  `platform` does. The app's link command lists them with dependents before
  their dependencies, since a static library must come before the libraries
  it uses.
- Native adapters are not published as packages. They stay in the project
  that uses them. Platform contagion follows source modules only, not
  registry packages, so a published adapter would need a new path to carry
  its `c-libs` to the app's link. `meta.toml` does not record `c-libs`, and
  publishing a module with `c-libs` is an error.

## Implementation Plan

Each step is implemented, verified by a separate review and committed.

1. `c.Ptr` and `c.CFloat` as numbers, `c.extern` and `c.variadic`, the type
   table with its attribute rule, and the `jo.c` pointer, memory, string,
   slot and `errno` API, through `jo compile --llvm --use-runtime-api c`. Move `LibC.jo` onto
   `c.extern`, keeping `Addr` for runtime declarations. Replace the owner
   tests in `CodeGen.scala` and `Allocations.scala` with a `c.extern` test,
   since the stubs lose `@intrinsic`. Tests call glibc:
   `strlen`, `getenv`, `snprintf` with a `double` and a `long`, `strtol` with
   an out-parameter, `sqrtf` and `strtof` with `c.CFloat`, `fromBytes` on
   invalid UTF-8, and keep `c.Ptr` handles in objects and lists under the
   ASan and stress modes of the GC tests.
2. `--c-lib`, `--c-lib-path` and `--c-object`. A test links a small C file
   compiled during the test, once as an object and once as a shared library.
3. `c.funPtr` and callbacks, with the `Allocations` change. A test sorts with
   `qsort` and a Jo comparator that allocates.
4. The native platform in the `jo` tool: the `Target` split, the runtime-API
   name, the `BuildSpec` checks, `c-libs` in `jo.toml`, and a release check
   that rejects modules with `c-libs`. A test project wraps a system
   library, such as zlib or sqlite, through an API module.
5. A guide, `docs/usage/guides/c-interop.md`, with the two memory rules, the
   type table and a worked adapter.

## Open Questions

- C globals such as `stdout` and `environ` could be reached with
  `c.symbolAddress("name")`. Deferred until an adapter needs it.
