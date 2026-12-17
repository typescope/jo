package sast

import Symbols.{ Symbol, TypeSymbol }
import Denotations.*

import ast.Positions.Span
import common.Debug

import scala.reflect.ClassTag

/** The type system of Jo  */
object Types:
  sealed abstract class Type extends Denotation:
    /** Approximate this type to by dealiasing and widening */
    def approx(using defn: Definitions): Type =
      defn.index.cache.approximate(this):
        TypeOps.approx(this)

    /** Whether the type is an error type
      *
      * Avoid type reduction as the types might not be well-formed.
      */
    def isError(using Definitions): Boolean =
      this.eq(ErrorType) || this.match
        case StaticRef(sym) if sym.isTerm =>
          // Don't recur to avoid loops
          sym.info `eq` ErrorType

        case _ =>
          false

    /** Whether the type is Void
      *
      * There is no way to write this type in the program. It is the type given
      * to while-loops, assignments and definitions.
      */
    def isVoidType: Boolean = this == VoidType

    def isAnyType: Boolean = this == AnyType

    def isBottomType: Boolean = this == BottomType

    def isRecordType(using Definitions): Boolean =
      this.approx.isInstanceOf[RecordType]

    def isUnionType(using Definitions): Boolean =
       // No polymorphism over union type thus only dealias no approximation
      approx.isInstanceOf[UnionType]

    /** Is the type a reference to a type alias */
    def isTypeRef: Boolean =
      this match
        case StaticRef(sym) => sym.isType
        case MemberRef(_, sym) => sym.isType
        case _ => false

    /** Is the type a reference to a term name */
    def isTermRef: Boolean =
      this match
        case StaticRef(sym) => !sym.isType
        case MemberRef(_, sym) => !sym.isType
        case _ => false

    def isInvokableType(using Definitions): Boolean =
      this.approx.isInstanceOf[InvokableType]

    def isProcType(using Definitions): Boolean =
      this.approx.isInstanceOf[ProcType]

    def isLambdaType(using Definitions): Boolean =
      this.approx.isInstanceOf[LambdaType]

    /** Is the current type after widening & dealiasing a class or interface type*/
    def isClassInfoType(using Definitions): Boolean =
      this.approx match
        case StaticRef(sym)      => sym.isOneOf(Flags.Class | Flags.Interface)
        case AppliedType(sym, _) => sym.isOneOf(Flags.Class | Flags.Interface)
        case _ => false

    /** Is the current type after dealiasing an interface type*/
    def isInterfaceType(using Definitions): Boolean =
      this.approx match
        case StaticRef(sym)      => sym.is(Flags.Interface)
        case AppliedType(sym, _) => sym.is(Flags.Interface)
        case _ => false

    /** Is the current type after widening and dealiasing an class type*/
    def isClassType(using Definitions): Boolean =
      this.approx match
        case StaticRef(sym)      => sym.is(Flags.Class)
        case AppliedType(sym, _) => sym.is(Flags.Class)
        case _ => false

    /** Is the current type after dealiasing the class type of a singleton object */
    def isSingletonObjectType(using Definitions): Boolean =
      this.approx match
        case StaticRef(sym)      => sym.isType && sym.is(Flags.Object)
        case _ => false

    def isPolyType(using Definitions): Boolean =
      this.approx match
        case procType: ProcType => procType.tparams.nonEmpty
        case _ => false

    def isValueType(using Definitions): Boolean =
      this match
        case VoidType | _: ProcType => false

        case refType: RefType =>
          val sym = refType.symbol

          !sym.isType && !sym.isFunction && !sym.isContainer
          || sym.isType && sym.asTypeSymbol.kind == Kind.Simple

        case _ => true

    /** Return the kind of type symbols and return None for non-value type. */
    def kind(using Definitions): Option[Kind] =
      this match
        case VoidType | _: ProcType =>
          None

        case refType: RefType if refType.symbol.isType =>
          Some(refType.symbol.asTypeSymbol.kind)

        case _ =>
          Some(Kind.Simple)

    def isFullyInstantiated: Boolean =
      val checker = new TypeOps.FullyInstantiatedChecker
      checker(this)(using ())

    def uninstantiated: Set[TypeVar] =
      val censor = new TypeOps.UninstantiatedCensor
      censor(this)(using ())

    /** Dealias a type
      *
      * Dealiasing only ensures that the two types are equivalent in terms of
      * subtyping, but not for member selection nor adaptation!
      *
      * Duck types and extension types are dealiased to their base types.
      */
    def dealias(using Definitions): Type = TypeOps.dealias(this)

    /** Widen a term reference to its underlying type */
    def widenTermRef(using Definitions): Type =
      this match
        case refType: RefType if !refType.symbol.isType => refType.info
        case _ => this

    /** Widen a constant type to its underlying type */
    def widenConstType(using Definitions): Type =
      this match
        case constType: ConstantType => constType.underlying
        case _ => this

    def widen(using Definitions): Type = TypeOps.widen(this)

    /** Find an annotation of a specific annotation symbol, searching through annotation layers.
      * Does not dealias — only peels `AnnotType` wrappers.
      */
    def getAnnotation(sym: Symbols.Symbol)(using Definitions): Option[Symbols.Annotation] =
      this match
        case AnnotType(base, annot) =>
          if annot.symbol == sym then Some(annot)
          else base.getAnnotation(sym)
        case _ => None

    def asRecordType(using Definitions): RecordType =
      this.approx.asInstanceOf[RecordType]

    def asUnionType(using Definitions): UnionType =
      // No polymorphism over union type thus only dealias no approximation
      this.approx.asInstanceOf[UnionType]

    def asInvokableType(using Definitions): InvokableType =
      this.approx.asInstanceOf[InvokableType]

    def asProcType(using Definitions): ProcType =
      this.approx.asInstanceOf[ProcType]

    def asLambdaType(using Definitions): LambdaType =
      this.approx.asInstanceOf[LambdaType]

    /** The unique class symbol this type refers to after widening and dealiasing */
    def classSymbol(using Definitions): TypeSymbol =
      this.approx.typeSymbolOpt match
        case Some(sym) if sym.is(Flags.Class) => sym
        case _ => throw new Exception("Not a class type: " + this)

    /** The class or interface this type refers to after widening and dealiasing */
    def classInfo(using Definitions): ClassInfo =
      this.approx.typeSymbolOpt match
        case Some(sym) if sym.isOneOf(Flags.Class | Flags.Interface) => sym.classInfo
        case _ => throw new Exception("Not a class type: " + this)

    /** The unique type symbol this type refers to after widening */
    def typeSymbol(using Definitions): TypeSymbol =
      this.typeSymbolOpt match
        case Some(sym) => sym
        case _ => throw new Exception("Not a type reference: " + this)

    /** The unique type symbol this type refers to after widening */
    def typeSymbolOpt(using Definitions): Option[TypeSymbol] =
      this.widen match
        case StaticRef(sym) if sym.isType => Some(sym.asTypeSymbol)
        case AppliedType(sym, _) if sym.isType => Some(sym.asTypeSymbol)
        case _ => None

    /** Is this type an interface type compatible with a lambda type
      *
      * An interface is compatible to a lambda type if
      *
      * - it only has a single abstract method, and
      * - the method does not have type parameters nor auto parameters
      */
    def isLambdaInterface(using Definitions): Boolean =
      getLambdaInterfaceMethod.nonEmpty

    /** If this type is an interface type compatible with a lambda type, return
      * the corresponding lambda type.
      *
      * See the documentation for `isLambdaInterface`.
      */
    def getLambdaInterfaceType(using Definitions): Option[LambdaType] =
      getLambdaInterfaceMethod.map: sym =>
        val procType = MemberRef(this, sym).info.asProcType
        LambdaType(
          procType.params.map(_.tpe),
          procType.resultType,
          procType.receives
        )

    def getLambdaInterfaceMethod(using Definitions): Option[Symbol] =
      this.approx.typeSymbolOpt match
        case Some(sym) if sym.isInterface =>
          val abstractMeths = sym.classInfo.allMethods.filter(_.is(Flags.Defer))
          abstractMeths match
             case meth :: Nil =>
               val procType = meth.tpe.asProcType
               if procType.isPolyType || procType.autos.nonEmpty then None
               else Some(meth)

             case _ => None

        case _ => None

    /** Convert Partial[T] to T if possible */
    def stripPartial(using defn: Definitions): Type =
      this match
        case AppliedType(ctor, targs) if ctor == defn.Partial =>
          targs.head

        case _ => this

    /** Get adapters from a duck type, following type aliases */
    def adapters(using Definitions): List[DuckAdapter] =
      this match
        case duckType: DuckType =>
          duckType.adapters

        case StaticRef(sym) if sym.isType && !sym.is(Flags.Defer) =>
          sym.info match
            case alias: TypeAlias => alias.body.adapters
            case tp: Type => tp.adapters
            case _ => Nil

        case AppliedType(tctor, targs) if !tctor.isGroundType =>
          tctor.info match
            case toi: TypeOperatorInfo => toi.instantiate(targs).adapters

            case _ => Nil

        case tvar: TypeVar if tvar.isInstantiated =>
          tvar.instantiated.adapters

        case _ =>
          Nil

    /** Is the type Partial[T] */
    def isPartial(using defn: Definitions): Boolean =
      this match
        case AppliedType(ctor, targs) if ctor == defn.Partial =>
          true

        case _ => false

    /** Is the type ..T */
    def isVararg(using defn: Definitions): Boolean =
      this match
        case AppliedType(ctor, targs) if ctor == defn.jo_Pack =>
          true

        case _ => false

    /** Convert ..T to T if possible */
    def stripVarargs(using defn: Definitions): Type =
      this match
        case AppliedType(sym, targs) if sym == defn.jo_Pack =>
          targs(0)

        case _ => this

    def isMixedType(using defn: Definitions): Boolean =
      this match
        case AppliedType(tctor, _) => tctor == defn.Mixed_type
        case _ => false

    def isNamedType(using defn: Definitions): Boolean =
      this match
        case AppliedType(tctor, _) => tctor == defn.Named_type
        case _ => false

    def isSubtype(that: Type)(using Definitions): Boolean =
      Subtyping.conforms(this, that)

    /** Get all views (direct and delegate-forwarded) of the underlying class type */
    def views(using Definitions): List[Type] =
      this.typeSymbolOpt match
        case Some(sym) if sym.isClass =>
          sym.classInfo.views.map(view => TypeOps.rebaseMemberType(view, this))

        case _ => Nil

    def getTermMember(name: String)(using Definitions): Option[Type] =
      def recur(tp: Type): Option[Type] = Debug.trace("getMember " + name + " on " + tp, enable = false):
        tp match
        case constType: ConstantType => recur(constType.underlying)

        case StaticRef(sym) =>
          sym.info match
            case alias: TypeAlias =>
              recur(alias.body)

            case tp: Type =>
              recur(tp)

            case info: ParamInfo =>
              recur(info.tpe)

            case info: AutoInfo =>
              recur(info.tpe)

            case ntable: NameTable =>
              ntable.resolveTerm(name).map(sym => StaticRef(sym))

            case cinfo: ClassInfo =>
              cinfo.getTermMember(this, name)

            case _ =>
              None

        case recordType: RecordType =>
          recordType.getFieldType(name)

        case refType: MemberRef =>
          recur(refType.info)

        case DuckType(baseType) =>
          recur(baseType)

        case AnnotType(base, _) =>
          recur(base)

        case tvar: TypeVar if tvar.isInstantiated =>
          recur(tvar.instantiated)

        case AppliedType(tctor, targs) =>
          tctor.info match
            case toi: TypeOperatorInfo =>
              if tctor.is(Flags.Defer) then None
              else recur(toi.instantiate(targs))

            case cinfo: ClassInfo =>
              cinfo.getTermMember(this, name)

            case _ => None

        case _ =>
          None
      end recur

      recur(this)

    /** The extension member `name` of this type.
      *
      * Only union types and deferred types have extension members, since
      * they have no members of their own. Such a type is named by a type
      * symbol whose info is a union type or that is deferred, and its
      * extension members are the functions with exactly one receiver
      * parameter that applies to the type (see `TypeOps.receiverApplies`),
      * defined in the companion section of the symbol: the section with the
      * same name and the same owner.
      *
      * Other type aliases are expanded, as in `getTermMember`: a value of type
      * `A`, where `type A = Option[Int]`, has the extension members of
      * `Option`. Only the last type symbol of an alias chain can name a union
      * type or a deferred type, so at most one companion section is consulted.
      */
    def getExtensionMember(name: String)(using Definitions): Option[Symbol] =
      def companionMember(typeSym: Symbol, receiverType: Type): Option[Symbol] =
        val owner = typeSym.owner
        if owner == null || !owner.isContainer then None
        else
          for
            section <- owner.nameTable.resolveContainer(typeSym.name)
            if section.isContainer && !section.isNamespace
            member <- section.nameTable.resolveTerm(name)
            if member.isExtensionMethod && TypeOps.receiverApplies(member.tpe.asProcType, receiverType)
          yield member

      def hasCompanionMembers(typeSym: Symbol): Boolean =
        typeSym.is(Flags.Defer) || (typeSym.info match
          case alias: TypeAlias => alias.body.is[UnionType]
          case toi: TypeOperatorInfo => toi.body.is[UnionType]
          case _ => false
        )

      def recur(tp: Type): Option[Symbol] =
        tp match
          case StaticRef(sym) if sym.isType =>
            if hasCompanionMembers(sym) then companionMember(sym, tp)
            else sym.info match
              case alias: TypeAlias => recur(alias.body)
              case _ => None

          case AppliedType(tctor, targs) =>
            if hasCompanionMembers(tctor) then companionMember(tctor, tp)
            else tctor.info match
              case toi: TypeOperatorInfo => recur(toi.instantiate(targs))
              case _ => None

          case StaticRef(sym) =>
            sym.info match
              case tp: Type => recur(tp)
              case info: ParamInfo => recur(info.tpe)
              case info: AutoInfo => recur(info.tpe)
              case _ => None

          case ref: MemberRef =>
            recur(ref.info)

          case constType: ConstantType =>
            recur(constType.underlying)

          case AnnotType(base, _) =>
            recur(base)

          case DuckType(base) =>
            recur(base)

          case tvar: TypeVar if tvar.isInstantiated =>
            recur(tvar.instantiated)

          case _ =>
            None
      end recur

      recur(this)

    /** The member selected by `e.name` for a value `e` of this type: a real
      * member if there is one, otherwise an extension member.
      */
    def getSelectableMember(name: String)(using Definitions): Option[Type] =
      getTermMember(name).orElse(getExtensionMember(name).map(StaticRef(_)))

    def hasSelectableMember(name: String)(using Definitions): Boolean =
      getSelectableMember(name).nonEmpty

    def selectableMember(name: String)(using Definitions): Type =
      getSelectableMember(name) match
        case Some(tp) => tp
        case None => throw new Exception(s"No selectable member $name in " + this)

    def termMember(name: String)(using Definitions): Type =
      getTermMember(name) match
        case Some(tp) => tp
        case None => throw new Exception(s"No member $name in " + this + ", approx = " + this.approx)

    def hasTermMember(name: String)(using Definitions): Boolean =
      getTermMember(name).nonEmpty

    /** If the current type is a parameterless monomorphic function type (may have
      * autos), return the result type.
      *
      * Otherwise, return approx type of the current type.
      */
    def effectiveResultType(using Definitions): Type =
      this match
        case refType: RefType if !refType.symbol.isType =>
          // For RefType (MemberRef, StaticRef), get the actual type and recurse
          refType.info.effectiveResultType

        case procType: ProcType if procType.tparams.isEmpty && procType.params.isEmpty =>
          procType.resultType

        case tp =>
          tp

    def isUnitType(using defn: Definitions): Boolean =
      this.dealias match
        case StaticRef(sym) if sym == defn.Unit_type => true
        case _ => false

    def isNumericType(using defn: Definitions): Boolean =
      this.approx match
        case StaticRef(tref) if defn.isNumeric(tref) => true
        case _ => false

    def isBoolType(using defn: Definitions): Boolean =
      this.approx match
        case StaticRef(tref) if tref == defn.Bool_type => true
        case _ => false

    def isNumericOrBoolType(using defn: Definitions): Boolean =
      this.approx match
        case StaticRef(tref) if defn.isNumericOrBool(tref) => true
        case _ => false

    def is[T <: Type : ClassTag]: Boolean =
      this match
        case _: T => true
        case _    => false

    def show(using Definitions): String = Printing.show(this)
  end Type

  case object VoidType extends Type

  case object AnyType extends Type

  case object BottomType extends Type

  case object ErrorType extends Type

  case class ConstantType(const: Constant) extends Type:
    def underlying(using defn: Definitions): Type =
      const match
        case _: Constant.Bool => defn.BoolType
        case _: Constant.Byte => defn.ByteType
        case _: Constant.Char => defn.CharType
        case _: Constant.Int => defn.IntType
        case _: Constant.Long => defn.LongType
        case _: Constant.Float => defn.FloatType
        case _: Constant.String => defn.StringType

  /** A proxy type may be reduced to other types in subtype and shape checking.
    *
    * In addition, proxy types can lead to loops in types, thus need to be
    * handled specially in subtyping and approximation.
    */
  sealed abstract class ProxyType extends Type

  sealed abstract class RefType extends ProxyType:
    val symbol: Symbol

    def info(using Definitions): Type

  /** A reference to a symbol who type is does not depend on any prefix */
  case class StaticRef(symbol: Symbol) extends RefType:
    def info(using Definitions): Type = symbol.tpe

  /** A reference to member symbol whose type depends on that of its prefix */
  case class MemberRef(prefix: Type, symbol: Symbol) extends RefType:
    assert(!symbol.isType, "No support for member types: " + symbol)

    def info(using Definitions): Type = TypeOps.rebaseMember(symbol, prefix)

  /** A part of a type with a specific name */
  case class NamedInfo[+T](name: String, info: T)

  /** A record type --- named tuples
    *
    */
  case class RecordType(fields: List[NamedInfo[Type]]) extends Type:
    val fieldNames: List[String] = fields.map(_.name)

    def getFieldType(field: String): Option[Type] =
      fields.collectFirst:
        case NamedInfo(f, tp) if f == field => tp

    def fieldType(name: String): Type =
      getFieldType(name).get

  /** A union type
    *
    * Each branch is a class type, a lambda type or a union type. After
    * flattening, each class appears at most once, and there is at most one
    * lambda branch.
    */
  case class UnionType(branches: List[Type])(using Definitions) extends Type:
    /** The flattened branches: a map from classes to class types and the lambda branch */
    private val flattened: (Map[Symbol, Type], List[Type]) =
      var classMap: Map[Symbol, Type] = Map.empty
      var lambdaTypes: List[Type] = List.empty

      def addClass(cls: Symbol, classType: Type): Unit =
        assert(!classMap.contains(cls), "duplicate class " + cls + " in " + this.show)
        classMap = classMap.updated(cls, classType)

      def addLambda(lambdaType: Type): Unit =
        assert(lambdaTypes.isEmpty, "duplicate lambda branch in " + this.show)
        lambdaTypes = lambdaType :: Nil

      branches.foreach: branch =>
        if branch.isClassType then
          val cls = branch.classSymbol
          addClass(cls, branch)

        else if branch.isLambdaType then
          addLambda(branch)

        else if branch.isUnionType then
          val unionType = branch.asUnionType
          unionType.classMap.foreach: (cls, tp) =>
            addClass(cls, tp)

          unionType.lambdaTypes.foreach: tp =>
            addLambda(tp)

        else
          throw new Exception("Expect union type, class type or lambda type, found = " + branch.show)

      (classMap, lambdaTypes)

    private def classMap: Map[Symbol, Type] = flattened._1

    val classes: List[Symbol] = classMap.keys.toList

    val lambdaTypes: List[Type] = flattened._2

    def classType(cls: Symbol): Type = classMap(cls)

    def getClassType(cls: Symbol): Option[Type] = classMap.get(cls)

    def hasClass(cls: Symbol): Boolean = classMap.contains(cls)

  /** Adapters for duck types */
  enum DuckAdapter:
    case Function(symbol: Symbol)
    case Member(name: String)

  /** Duck type: compile-time duck typing with explicit adapters */
  case class DuckType(baseType: Type)(val adaptersLazy: LazyValue[List[DuckAdapter]]) extends Type:
    def adapters = adaptersLazy.value

  /** Annotation type: base type with a compile-time hint annotation.
    *
    * Transparent to the type system — subtyping, inference, and member
    * resolution all treat `AnnotType(base, _)` as `base`. The annotation
    * is preserved for backend-specific processing (e.g. `@py.keyword`).
    */
  case class AnnotType(base: Type, annot: Symbols.Annotation) extends Type

  sealed trait InvokableType extends Type:
    def tparams: List[Symbol]
    def paramTypes: List[Type]
    def autoTypes: List[Type]
    def resultType: Type

    def preParamTypes: List[Type]
    def postParamTypes: List[Type]

    def hasVararg(using Definitions): Boolean

  /** The type for lambdas, e.g. Int => Int receives indent */
  case class LambdaType(params: List[Type], resultType: Type, receives: List[Symbol]) extends InvokableType:
    def tparams: List[Symbol] = Nil
    def paramTypes: List[Type] = params
    def autoTypes: List[Type] = Nil

    def preParamTypes: List[Type] = Nil
    def postParamTypes: List[Type] = params

    def hasVararg(using Definitions): Boolean = false

    def toProcType: ProcType =
      val paramInfos = params.zipWithIndex.map:
        case (paramType, i) => ParamInfo("p" + i, paramType)

      ProcType(
        tparams = Nil,
        params = paramInfos,
        autos = Nil,
        resultType = resultType,
        receivesInfo = receives,
        preParamCount = 0,
        preTypeParamCount = 0
      )

  /** either the fun symbol or a list of effects */
  type ReceivesInfo = Symbol | List[Symbol]

  /** The type of a function, method or pattern predicates */
  case class ProcType
    (tparams: List[Symbol],
      params: List[ParamInfo],
      autos: List[AutoInfo],
      resultType: Type,
      receivesInfo: ReceivesInfo,
      preParamCount: Int,
      preTypeParamCount: Int)
  extends InvokableType:
    assert(preTypeParamCount >= 0 && preTypeParamCount <= tparams.size, s"preTypeParamCount = $preTypeParamCount, tparam.size = ${tparams.size}")

    val preParamTypes: List[Type] = params.take(preParamCount).map(_.tpe)
    val postParamTypes: List[Type] = params.drop(preParamCount).map(_.tpe)

    val paramTypes: List[Type] = params.map(_.tpe)

    val paramCount: Int = params.size
    val tparamCount: Int = tparams.size
    val preTparams: List[Symbol] = tparams.take(preTypeParamCount)
    val postTparams: List[Symbol] = tparams.drop(preTypeParamCount)

    val autoTypes: List[Type] = autos.map(_.tpe)

    val allParamTypes: List[Type] = paramTypes ++ autoTypes
    val allParamCount: Int = allParamTypes.size

    /** Unlike types, context parameter inference supports cycles thus its
      * computation must be delayed and be handled indirectly via the effect
      * engine.
      */
    def receives(using defn: Definitions): List[Symbol] =
      receivesInfo match
        case sym: Symbol => defn.index.receives(sym)
        case effs: List[Symbol] => effs

    def hasVararg(using defn: Definitions): Boolean =
      paramCount > 0 && paramTypes.last.isVararg

    def instantiate(targs: List[Type])(using Definitions): ProcType =
      assert(tparamCount == targs.size, "expect " + tparamCount + ", found = " + targs.size)
      TypeOps.substSymbols(this.copy(tparams = Nil, preTypeParamCount = 0), tparams, targs).as[ProcType]

    /** Instantiate only the prefix type parameters.
      *
      * Used by extension methods where the receiver determines extension-header
      * type parameters, while method type parameters stay polymorphic.
      */
    def instantiatePreTypeParams(targs: List[Type])(using Definitions): ProcType =
      assert(preTypeParamCount == targs.size, "expect " + preTypeParamCount + ", found = " + targs.size)
      val substTp = TypeOps.substSymbols(this, preTparams, targs).as[ProcType]
      substTp.copy(
        tparams = substTp.tparams.drop(preTypeParamCount),
        preTypeParamCount = 0
      )

    def prepend(paramsToAdd: List[ParamInfo]): ProcType =
      this.copy(params = paramsToAdd ++ params)

    def append(paramsToAdd: List[ParamInfo]): ProcType =
      this.copy(params = params ++ paramsToAdd)

    def postParamCount = params.size - preParamCount

    /** ProcType with pre-params removed (post-params, autos, result remain).
      * Used to compute the type of a partial Apply for extension methods.
      */
    def postProcType: ProcType =
      assert(preParamCount > 0, this)

      ProcType(
        tparams = tparams,  // instantiatePreTypeParams already removed pre-type-params
        params = params.drop(preParamCount),
        autos = autos,
        resultType = resultType,
        receivesInfo = receivesInfo,
        preParamCount = 0,
        preTypeParamCount = 0
      )

    def resCount = if resultType.isVoidType then 0 else 1

  case class AppliedType
    (tctor: Symbol, targs: List[Type])
  extends ProxyType:
    assert(targs.nonEmpty, this)

  /** TypeVars are local to a source file thus it may take a span */
  class TypeVar(val name: String, val span: Span)(using context: TypeVars) extends Type:
    context.add(this)

    override def toString = "TypeVar(" + name + ")"

    def container: TypeVars = context

    def isInstantiated: Boolean = context.isInstantiated(this)

    def instantiated: Type = context.instantiated(this)

    def checkSubtype(tp: Type)(using Definitions): List[Subtyping.Task] =
      context.isSubtype(this, tp)

    def checkSuptype(tp: Type)(using Definitions): List[Subtyping.Task] =
      context.isSuptype(this, tp)
