# Section Definitions

Sections organize related definitions into named groups, providing a namespace for functions, types, and other definitions.

## Basic Sections

Group related functionality:

```jo
section Database
  def connect(url: String): Connection = ...
  def query(sql: String): ResultSet = ...
  def close(conn: Connection): Unit = ...
end

section Validation
  def validateEmail(email: String): Bool = ...
  def validateAge(age: Int): Bool = ...
  def validatePassword(password: String): Bool = ...
end
```

## Accessing Section Members

Use qualified names to access section members:

```jo
section MathUtils
  def square(x: Int): Int = x * x
  def cube(x: Int): Int = x * x * x
end

// Access with qualified name
val result = MathUtils.square(5)
val volume = MathUtils.cube(3)
```

## Nested Sections

Sections can be nested:

```jo
section App
  section Database
    def connect(): Connection = ...
    def disconnect(): Unit = ...
  end

  section UI
    def render(): Unit = ...
    def update(): Unit = ...
  end
end

// Access nested sections
App.Database.connect()
App.UI.render()
```

## Section Contents

Sections can contain various definitions:

```jo
section UserManagement
  // Type definitions
  type UserId = Int
  type UserRole = String

  // Class definitions
  class User(id: UserId, name: String, role: UserRole)

  // Function definitions
  def createUser(name: String, role: UserRole): User = ...
  def deleteUser(id: UserId): Unit = ...
  def updateUser(user: User): Unit = ...

  // Pattern definitions
  pattern Admin: Partial[User] =
    case u if u.role == "admin"
end
```

## Importing Section Members

An import names the section by its full path. For a section `UserManagement` defined in
the namespace `app`:

```jo
import app.UserManagement.*

// Now can use without qualification
val user = createUser("Alice", "admin")
```

## Companion Sections

A section with the same name as a type, defined in the same scope, is the
*companion section* of that type. A union type or an abstract type has no
members of its own. A function in its companion section that has exactly one
receiver parameter can be called with dot syntax on values of the type. Such a
function is an *extension member* of the type.

```jo
union Shape = Circle(r: Int) | Square(side: Int)

section Shape
  def (shape: Shape) area: Int =
    match shape
    case Circle(r) => 3 * r * r
    case Square(side) => side * side
end

val s: Shape = Circle(2)
s.area              // 12, the same as Shape.area(s)
```

The receiver may have type parameters. Each type parameter declared before
the receiver must occur in the receiver type, so that it can be inferred from
the receiver:

```jo
union Option[T] = Some(value: T) | None

section Option
  def [T](opt: Option[T]) getOrElse(default: T): T =
    match opt
    case Some(value) => value
    case None => default
end
```

For `e.m`, where `e` has type `T`:

1. If `T` has a member `m`, `e.m` selects that member.
2. Otherwise, expand the type aliases of `T` until reaching the type that names
   a union type or an abstract type. If its companion section has a function
   `m` with one receiver parameter that accepts `e`, `e.m` calls that function
   with `e` as the receiver.

Type aliases are expanded, so a value of type `Opt`, where
`type Opt = Option[Int]`, has the extension members of `section Option`. Only
the last type of an alias chain can be a union type or an abstract type, so
there is never more than one companion section to choose from.

A class declares its members in its body, so it has no extension members: the
companion section of a class, or of an alias of a class, is an ordinary
section. A type inferred structurally, such as `Some[Int] | None`, is not named
by a type definition, so it has no extension members either.

An abstract type gets its operations the same way. The standard library
declares `type Bytes` and defines `b.size`, `b.get(i)` and the other operations
in `section Bytes`.

Prefix operators work the same way: `-s` calls a receiver function `~-` in
the companion section, as in `def (shape: Shape) ~- : Shape`.

Extension members also take part in member candidates for autos (`[T].m`) and
in member adapters (`.toString`), so `println` works on a union whose
companion section defines `toString`.

## See Also

- [Name Universes](../names.md) - Namespace system
- [Function Definitions](function-definitions.md) - Defining functions in sections
- [Type Definitions](type-definitions.md) - Defining types in sections
- [Union Definitions](union-definition.md) - Methods on unions via companion sections
