# Type Inference

Jo performs local type inference, reducing the need for explicit type annotations while maintaining type safety.

## Value Inference

Type is inferred from the initializer:

```jo
// Type inferred as List[Int]
val numbers = [1, 2, 3, 4, 5]

// Type inferred as String
val message = "Hello, World!"

// Type inferred as Some[Int]
val maybeNumber = Some(42)

// Type inferred as Bool
val flag = true
```

## Lambda Parameter Inference

Lambda parameters must either all have type annotations or all omit them.
When annotations are omitted, their types can be inferred from usage or from the expected type:

```jo
def square(n: Int): Int = n * n

// `x` inferred to have type `Int` from its use as an argument of `square`
val quad = x => square(square(x))

// `x` inferred to have type `String`
val log: String => Unit = x => println(x)
```

## Type Parameter Inference

Type parameters are inferred from arguments:

```jo
def identity[T](x: T): T = x

// T inferred as Int
val num = identity(42)

// T inferred as String
val str = identity("hello")

// T inferred as List[Int]
val list = identity([1, 2, 3])
```

## Return Type Inference

Function return types are inferred from the body:

```jo
// Return type inferred as Int
def square(x: Int) = x * x

// Return type inferred as String
def findUser(id: Int) =
  getUserName(id)
```

## Context Parameter Inference

Context parameter requirements are inferred from function calls:

```jo
// Context parameters inferred from body
def process(message: String) =      // Inferred: receives IO.stdout
  println(message)                  // Uses 'IO.stdout'
```

## When Annotations Are Required

Some situations require explicit type annotations:

### 1. Recursive Functions

Return type must be explicit for recursion:

```jo
// error: Recursive function needs explicit return type: factorial
def factorial(n: Int) =
  if n <= 1 then 1 else n * factorial(n - 1)

// ok: explicit return type
def factorial(n: Int): Int =
  if n <= 1 then 1 else n * factorial(n - 1)
```

### 2. Ambiguous Contexts

Explicit annotation clarifies intent:

```jo
// error: Cannot find common result type, tp1 = Int, tp2 = String
val value = if condition then 42 else "hello"

// Clear intent with annotation
val value: String = if condition then "42" else "hello"
```

## Type Inference Algorithm

Jo uses bidirectional type checking:

1. **Inference mode**: Infer type from expression
2. **Checking mode**: Check expression against expected type

This approach enables:

- Local type inference
- Better error messages
- Efficient type checking

Jo intentionally employs a _greedy_ strategy [1, 2] in type inference to keep the algorithm simple.
The early instantiation has the advantage of enabling more type adaptations.

It is Jo's design philosophy that programmers should make their intent clear
with explicit type annotation when it is not obvious instead of complicating
type inference.


## References

- [1] Luca Cardelli. [An implementation of F<:](http://lucacardelli.name/Papers/SRC-097.pdf),  1993.
- [2] Jana Dunfield. [Greedy bidirectional polymorphism](https://dl.acm.org/doi/abs/10.1145/1596627.1596631), ML '09, 2009.
- [3] Martin Odersky, et al. [Colored local type inference](https://dl.acm.org/doi/10.1145/360204.360207), POPL, 2001.
