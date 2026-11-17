# Calling C Libraries from Native Jo Programs

Status: design, not implemented. Revised after a review against the code.

This document designs how Jo programs compiled with the LLVM backend call C
functions, such as those of glibc, and link with C libraries. It follows the
FFI model of the Python and Ruby platforms: the escape hatch lives in a thin
adapter module, and the code above it is ordinary Jo.

## Goals

- Call C functions whose parameters and results are integers, `double` or
  pointers, including variadic ones like `snprintf`.
- Link with system and local C libraries and object files.
- Keep the memory rules of the LLVM backend unchanged and easy to state.
- Build native apps with the `jo` tool, not only with `jo compile --llvm`.

Not goals for now: `float` (32-bit) values, structs passed by value, C
globals, C++ libraries, threads started by C code, generating bindings from C
headers, platforms other than Linux on x86-64 and AArch64.

## What Exists Today

The LLVM runtime already calls the C library, but only from inside the
runtime.

- `runtime/native/libc/LibC.jo` declares C functions as stubs in the
  namespace `jo.runtime.native.LibC`: `write`, `exit`, `calloc`, `free`,
  `getenv`, `snprintf` and a few others.
- `CodeGen.scala` turns a call of any def owned by `LibC` into a call of an
  external C function with the same name, and emits a `declare` for it.
  `snprintf` is the only variadic function, special-cased by name.
  `Allocations.scala` also tests the owner, to treat a C call as allocating
  no object.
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
- The `jo` tool knows the platforms `pure`, `python` and `ruby` only. It
  cannot build LLVM apps.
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

`c.Ptr` is a 64-bit number, like `Long`, not a GC pointer. It is untagged in
locals and parameters, and boxed with the `Long` box when it is stored in a
generic position, such as a `List[c.Ptr]` or a field of type `Any`. A field
of type `c.Ptr` in a class is a plain number slot: the trace skips it, a
store into it needs no barrier, and returning it from a function that opens a
region does not touch the region.

The backend converts with `inttoptr` and `ptrtoint` only at `c.extern` calls
and in the read and write primitives. So a C pointer can live anywhere a
`Long` can, and an adapter can keep handles in its objects:

```jo
class Db(handle: c.Ptr)
```

`c.Ptr` is distinct from the runtime's `Addr`, which points into GC buffers
and which the GC checks.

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
  signature, including `noreturn`.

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
`Bool` and `Byte` zero-extend to `int`. Declarations of the same variadic
symbol must agree on the fixed parameters only. This generalizes what
`snprintf` does today.

### Where `c.extern` is visible

The annotations and the whole namespace `jo.c` live in `libs/runtime-llvm`,
like `jo.py` lives in the Python runtime library. Only a module compiled with
the C runtime API sees them, so code for other backends cannot name them, and
platform contagion keeps other backends from linking such modules. The type
checker needs no knowledge of the backend.

The runtime API gets its own name, `--use-runtime-api c`, mapped to
`libs/runtime-llvm` in `Config.runtimeApiPath`. That fixes the clash with
`native`, which names the 32-bit runtime outside `--llvm`.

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
| `c.Ptr` | any pointer | `ptr` | `ptr` |
| `Unit` | `void` (result only) | | `void` |
| `Bottom` | a `noreturn` function (result only) | | `void`, then `unreachable` |

The rule behind the attributes: the side that produces a narrow value
extends it. A Jo caller extends `bool` and `uint8_t` arguments, which is
correct on x86-64 and AArch64 alike. Jo assumes nothing about the upper bits
of a narrow result, so a `bool` result is read as `i8` and compared with 0.
No `signext` is emitted for `int`, as clang does on both targets.

Any other type, such as `String`, `Array` or a class, is an error at the
declaration. Converting is explicit, see the next section. Every place where
a Jo value turns into a C value is a call the reader can see.

Unsupported C types, for now: `float`, `char` (signed on x86-64, unsigned on
AArch64), `signed char`, `short`, `unsigned short`, `int8_t`, `int16_t`.
Unsigned types of 32 and 64 bits use `Int` and `Long` with the same bits.
Code that needs the unsigned value converts it explicitly.

## Data Across the Boundary

The namespace `jo.c` provides what an adapter needs.

Pointers:

```jo
type Ptr                                   // a 64-bit number, see Pointers
def null: Ptr
def fromLong(n: Long): Ptr                 // for constants like (void*)-1
def (p: Ptr) toLong: Long
def (p: Ptr) isNull: Bool
def (p: Ptr) + (offset: Long): Ptr
def (p: Ptr) == (q: Ptr): Bool
```

Reads and writes at a byte offset:

```jo
def (p: Ptr) readByte(offset: Long): Byte
def (p: Ptr) readInt(offset: Long): Int
def (p: Ptr) readLong(offset: Long): Long
def (p: Ptr) readFloat(offset: Long): Float
def (p: Ptr) readPtr(offset: Long): Ptr
// and the matching write* operations
```

C memory, where both functions abort when the allocation fails:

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
  c.withCString path: p =>
    if open(p, slot) != 0 then abort "cannot open"
  slot.readPtr 0
```

Strings, always copied:

```jo
def withCString[T](s: String, f: Ptr => T): T   // NUL-terminated C copy, freed after f
def toCString(s: String): Ptr                   // malloc'd copy, the caller frees it
def fromCString(p: Ptr): String                 // copies the bytes up to the NUL
def fromBytes(p: Ptr, size: Long): String       // copies size bytes
```

`fromCString` and `fromBytes` abort on a null pointer and on bytes that are
not valid UTF-8, since the runtime assumes valid UTF-8 in every `String`.
Use `copyBytes` for arbitrary bytes. Neither function frees `p`: whether the
caller frees a string returned by C depends on the library. For example
`sqlite3_errmsg` returns a string owned by sqlite, while `sqlite3_mprintf`
returns one the caller frees with `sqlite3_free`.

Byte buffers:

```jo
def withBytes[T](b: Bytes, f: Ptr => T): T   // the data of b, read-only, valid inside f
def copyBytes(p: Ptr, size: Long): Bytes
```

`withBytes` passes a pointer to the data of `b` without copying. `b` lives
during `f`, since it was allocated before `withBytes` was called and regions
close in reverse order, and objects never move. `Bytes` is immutable, so C
may only read the bytes. Output goes through C memory: `malloc`, the C call,
`copyBytes`, `free`.

`errno`:

```jo
def errno(): Int
```

It hides the difference between glibc's `__errno_location` and other C
libraries. Read it right after the failing call, before anything that may
allocate, because the region code calls `calloc` and `free`.

Structs are reached through a pointer and the offsets of their fields. The
adapter writes the offsets as constants and checks them against the C header
in a test, compiled with a small C program. Constants from C macros are
copied the same way.

## Callbacks

Some C APIs take a function pointer, like `qsort` or `sqlite3_exec`. The
first version supports top-level functions:

```jo
def compareInts(a: c.Ptr, b: c.Ptr): Int receives none =
  val x = a.readInt 0
  val y = b.readInt 0
  if x < y then -1 else if x > y then 1 else 0

qsort(base, n, 4, c.funPtr(compareInts))
```

- `c.funPtr(f)` takes the name of a top-level function whose types are all in
  the table above and that declares `receives none`. It returns its address
  as a `c.Ptr`.
- The backend defines such a function with C results: `void` for `Unit`, and
  `zeroext` on a `Bool` or `Byte` result. It assumes nothing about the upper
  bits of narrow parameters.
- The callback must run synchronously, on the thread that made the call,
  before the call returns. The runtime is single-threaded. The regions of the
  callback open above those of the caller and close before the C call
  returns. Jo has no exceptions, and `abort` exits the process, so a callback
  always returns to C.
- A `c.extern` call never passes a result level, so a callback allocates its
  result in its own region, as for any indirect call.
- A C call that receives a `c.funPtr` value can run Jo code that allocates.
  `Allocations.scala` must count it as an indirect call instead of a call
  that allocates nothing.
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
- `checkFFIDeps` forbids a module without FFI to depend check-visibly on a
  module with FFI. So ordinary Jo code reaches an adapter the same way it does
  on Python: through an API module of `defer def`s, implemented by the
  adapter and wired with `links`, as `docs/usage/guides/ffi.md` describes.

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
links = [{ from = "sqliteapi.open", to = "sqliteadapter.open" }]
```

- `c-libs`, `c-lib-paths` and `c-objects` spread to every app that depends on
  the module, including through `link = true` dependencies, the same way
  `platform` does. The app's link command collects them in dependency order.
- The generated `meta.toml` of a module records its own C libraries. An
  app collects them from its dependencies when it links, since `link = true`
  dependencies are omitted from `meta.toml`.
- Published dependencies must be `pure`, so an adapter is not published as a
  package. It lives in the project that uses it, like Python adapters.

## Implementation Plan

Each step is implemented, verified by a separate review and committed.

1. `c.Ptr` as a number, `c.extern` and `c.variadic`, the type table with its
   attribute rule, and the `jo.c` pointer, memory, string, slot and `errno`
   API, through `jo compile --llvm --use-runtime-api c`. Move `LibC.jo` onto
   `c.extern`, keeping `Addr` for runtime declarations, and remove the owner
   tests in `CodeGen.scala` and `Allocations.scala`. Tests call glibc:
   `strlen`, `getenv`, `snprintf` with a `double` and a `long`, `strtol` with
   an out-parameter, and keep `c.Ptr` handles in objects and lists under the
   ASan and stress modes of the GC tests.
2. `--c-lib`, `--c-lib-path` and `--c-object`. A test links a small C file
   compiled during the test, once as an object and once as a shared library.
3. `c.funPtr` and callbacks, with the `Allocations` change. A test sorts with
   `qsort` and a Jo comparator that allocates.
4. The native platform in the `jo` tool: the `Target` split, the runtime-API
   name, `c-libs` in `jo.toml` and `meta.toml`. A test project wraps a system
   library, such as zlib or sqlite, through an API module.
5. A guide, `docs/usage/guides/c-interop.md`, with the two memory rules, the
   type table and a worked adapter.

## Open Questions

- Is `--use-runtime-api c` the right name, or should `native` mean the LLVM
  runtime everywhere and the 32-bit backends get another name?
- Should `fromCString` abort on invalid UTF-8, or replace bad bytes with
  U+FFFD? Aborting is simpler and keeps errors visible.
- `float` values need a Jo representation. An annotation type on `Float`,
  like `x: Float @c.float32`, would let the backend convert at the boundary
  without a new primitive type. Deferred until an adapter needs it.
- C globals such as `stdout` and `environ` could be reached with
  `c.symbolAddress("name")`. Deferred until an adapter needs it.
