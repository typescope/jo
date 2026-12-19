package typing

import ast.Positions.*
import ast.{ Trees => Ast }

import sast.*
import sast.Trees.*
import sast.Symbols.*
import sast.Types.*

import reporting.Reporter
import reporting.Config

import Inference.*

import common.OutOfBand
import common.Debug

/** Perform checks related to types  */
object Checker:
  /** Check kind of a type without forcing class contents or type-definition bodies. */
  def checkKind(tctor: TypeTree, targs: List[TypeTree], kind: Kind)(using Reporter, Source): Boolean =
    kind match
      case Kind.Arrow(args, to) =>
        if args.size == targs.size then
          // only simple kinded type parameters are supported
          true

        else
          val size = args.size
          Reporter.error(s"The type constructor specifies $size parameter(s), found = ${targs.size}", tctor.pos)
          false

      case Kind.Simple =>
        if targs.size != 0 then
          Reporter.error(s"The type does not take parameters", tctor.pos)
          false

        else
          true

  def checkTypeApply(fun: Word, targs: List[TypeTree], span: Span)(using Definitions, Reporter, Source): Word =
    if !fun.tpe.isPolyType then
      Reporter.error(s"Expect a poly function type, found = ${fun.tpe.show}", fun.pos)
      errorWord(span)
    else
      val polyType = fun.tpe.asProcType
      if polyType.tparamCount != targs.size then
        Reporter.error(s"Expect ${polyType.tparamCount} args, found = ${targs.size}", (targs.head.span | targs.last.span).toPos)
        errorWord(fun.span | targs.last.span)
      else
        TypeApply(fun, targs)(span)

  /** True for types that may be silently dropped without a warning.
    *
    * Covers Unit, Bottom, void, and types implementing the dynamic-interop
    * protocol (e.g. rb.Dynamic): their values have no meaningful Jo
    * semantics and are routinely discarded after FFI calls.
    */
  def canSilentDrop(tp: Type)(using Definitions): Boolean =
    tp.isUnitType
    || tp.isVoidType
    || tp.dealias.isBottomType
    || tp.isError
    || tp.getTermMember("callDynamic").isDefined
    || tp.getTermMember("selectDynamic").isDefined

  /** True when the value of `word` may be dropped without a warning.
    *
    * Either its type never carries meaning (see above), or the definition the
    * call targets is marked `@discardableResult` — the case of a method that
    * returns its own receiver so that calls can be chained.
    */
  def canSilentDrop(word: Word)(using defn: Definitions): Boolean =
    canSilentDrop(word.tpe)
    || calleeOf(word).exists(_.hasAnnotation(defn.discardableResult))

  /** The definition a call targets.
    *
    * `adaptParameterless` has already run, so every call is an `Apply`, even a
    * parameterless one; `funSymbol` and `memberSymbol` between them cover the
    * prefixed and unprefixed targets and see through a `TypeApply`.
    */
  private def calleeOf(word: Word)(using Definitions): Option[Symbol] =
    word match
      case apply: Apply  => apply.funSymbol.orElse(apply.memberSymbol)
      case Encoded(expr) => calleeOf(expr)
      case _             => None

  def checkValueType(word: Word)(using Definitions, Reporter, Source): Unit =
    checkValueType(word.tpe, word.pos)

  def checkValueType(tp: Type, pos: SourcePosition)(using Definitions, Reporter): Boolean =
    if tp.isInstanceOf[ProcType] then
      Reporter.error(s"Expect value type, found a function", pos)
      false

    else
      def error(kind: Option[Kind]): Boolean =
        val explain = kind match
          case Some(kind) => ", but found a type of kind " + kind.show
          case None => ", but found a non-value type"

        Reporter.error(s"Expect value type" + explain, pos)
        false

      tp match
        case VoidType | _: ProcType => error(None)

        case refType: RefType =>
          val sym = refType.symbol

          if sym.isType then
            sym.asTypeSymbol.kind match
              case Kind.Simple => return true
              case kind => error(Some(kind))

          else
            if sym.isFunction || sym.isContainer then error(None)
            else true

        case _ => true

  def checkMutable(sym: Symbol, pos: SourcePosition)(using Reporter): Unit =
    if !sym.isMutable then
      Reporter.error(sym.name + " is not a mutable value", pos)

  def checkAccess(target: Symbol, scopeOwner: Symbol, span: Span)(using Reporter, Source): Unit =
    target.visibleScope match
      case VisibleScope.Limit(container) =>
        if !scopeOwner.containedIn(container) then
          Reporter.error("Cannot access the private member " + target + ", limit = " + container + ", site = " + scopeOwner, span.toPos)

      case _ =>

  def checkInstantiated(tvars: TypeVars)(using Reporter, Source, Definitions): Unit =
    for tvar <- tvars.typeVars if !tvar.isInstantiated do
      // Initialize to respect invariant
      Reporter.error("Cannot infer a type for type variable " + tvar.show, tvar.span.toPos)
      Subtyping.conforms(BottomType, tvar)

  def visibility(defn: Ast.Def, owner: Symbol)(using rp: Reporter, so: Source): Visibility =
    def resolveEnclosingContainer(name: String): Option[Symbol] =
      if owner.isContainer && name == owner.name then Some(owner)
      else owner.ownersIterator.find(sym => sym.isContainer && sym.name == name)

    defn.modifiers.find(_.isPrivate) match
      case Some(Ast.Modifier.Private(qualOpt)) =>
        qualOpt match
           case Some(qual) =>
             resolveEnclosingContainer(qual.name) match
               case Some(symbol) =>
                 val visibility = Visibility.Private(symbol)
                 if !owner.visibleScope.contains(VisibleScope.Limit(symbol)) then
                   Reporter.error("Visibility cannot be greater than parent", qual.pos)
                   Visibility.Default
                 else
                   visibility

               case None =>
                 Reporter.error("Cannot find an enclosing container named " + qual.name, qual.pos)
                 Visibility.Default

           case None =>
             Visibility.Private(owner)

      case _ => Visibility.Default

  /** Check that each type parameter declared before the receiver of a
    * receiver function occurs in the receiver's type.
    *
    * These type parameters are inferred from the receiver alone, when the
    * function is called as `e.m(...)` or `e m ...`.
    */
  def checkReceiverTypeParams(funSym: Symbol, pos: SourcePosition)(using Definitions, Reporter): Unit =
    val procType = funSym.tpe.asProcType
    val receiverTypes = procType.preParamTypes
    val missing = procType.preTparams.filterNot: tparam =>
      receiverTypes.exists(tp => TypeOps.mentions(tp, tparam))

    for tparam <- missing do
      Reporter.error(
        s"The type parameter ${tparam.name} of ${funSym.name} does not occur in the receiver type, so it cannot be inferred",
        pos)

  def checkModifiers(defn: Ast.Def)(using rp: Reporter, so: Source): Flags =
    val mods = defn.modifiers
    if mods.isEmpty then return Flags.empty

    var flags = Flags.empty

    defn match
      case fdef: Ast.FunDef =>
        mods.foreach:
          case _: Ast.Modifier.Private =>

          case _: Ast.Modifier.Defer =>
            flags = flags | Flags.Defer

            // Deferred function with default implementation
            if !fdef.body.isEmptyBlock then
              flags = flags | Flags.Default

      case _: Ast.ValDef =>
        mods.foreach:
          case _: Ast.Modifier.Private =>
          case mod =>
            Reporter.error("The modifier " + mod.show + " is not allowed for value definition", mod.pos)

      case _: Ast.PatDef =>
        mods.foreach:
          case _: Ast.Modifier.Private =>
          case mod =>
            Reporter.error("The modifier " + mod.show + " is not allowed for pattern definition", mod.pos)

      case _: Ast.ParamDef =>
        mods.foreach:
          case _: Ast.Modifier.Private =>
          case mod =>
            Reporter.error("The modifier " + mod.show + " is not allowed for context parameter definition", mod.pos)

      case _: Ast.ClassDef =>
        mods.foreach:
          case _: Ast.Modifier.Private =>
          case mod =>
            Reporter.error("The modifier " + mod.show + " is not allowed for class definition", mod.pos)

      case _: Ast.ObjectDef =>
        mods.foreach:
          case _: Ast.Modifier.Private =>
          case mod =>
            Reporter.error("The modifier " + mod.show + " is not allowed for object definition", mod.pos)

      case _: Ast.InterfaceDef =>
        mods.foreach:
          case _: Ast.Modifier.Private =>
          case mod =>
            Reporter.error("The modifier " + mod.show + " is not allowed for interface definition", mod.pos)

      case _: Ast.TypeDef =>
        mods.foreach:
          case _: Ast.Modifier.Private =>
          case mod =>
            Reporter.error("The modifier " + mod.show + " is not allowed for type definition", mod.pos)

      case _: Ast.UnionDef =>
        mods.foreach: mod =>
          Reporter.error("The modifier " + mod.show + " is not allowed for union definition", mod.pos)

      case _: Ast.AutoDef =>
        mods.foreach: mod =>
          Reporter.error("The modifier " + mod.show + " is not allowed for auto definition", mod.pos)

      case _: Ast.Section =>
        mods.foreach:
          case _: Ast.Modifier.Private =>
          case mod =>
            Reporter.error("The modifier " + mod.show + " is not allowed for section definition", mod.pos)

      case _: Ast.AnnotationDef =>
        mods.foreach:
          case _: Ast.Modifier.Private =>
          case mod =>
            Reporter.error("The modifier " + mod.show + " is not allowed for annotation definition", mod.pos)

    end match

    flags

  def checkCapture(sym: Symbol, pos: SourcePosition)(using sc: Scope, rp: Reporter): Unit =
    if sym.isMutable && !sym.isField then
      // check no capture of mutable local vars
      if sc.owner.enclosingFunction != sym.enclosingFunction then
        Reporter.error("Cannot capture local mutable variable " + sym.name, pos)

  /** Check shadowing of local definitions */
  def checkShadowing(sym: Symbol)(using sc: Scope, rp: Reporter, config: Config, defn: Definitions): Unit =
    if !Config.checkShadowing.value then return

    // In the constructor, a field can shadow a constructor parameter
    // An explicit `this` check can be used to enforce selection on this.
    val outer =
      sc.outerOpt match
        case Some(outer) => outer
        case None => throw new Exception("Unexpected root scope: check shadowing can only performed for a local scope")

    given OutOfBand = new OutOfBand
    outer.resolveTermOpt(sym.name) match
      case Some(shadowed) if shadowed.isLocal && shadowed.owner == sym.owner =>
        Reporter.error(s"The definition `$sym` shadows another local definition with the same name", sym.sourcePos)

      case _ =>

  def commonResultType(tp1: Type, tp2: Type, pos: SourcePosition)(using Definitions, Reporter, TargetType): Type =
    val commonTypeOpt = Inference.commonResultType(tp1, tp2)
    commonTypeOpt match
      case Some(tp) => tp
      case None =>
        Reporter.error(s"Cannot find common result type, tp1 = ${tp1.widen.show}, tp2 = ${tp2.widen.show}", pos)
        ErrorType

  def adaptParameterless(word: Word, targetType: TargetType)(using Definitions, Scope, Reporter, Source, TypeVars, Config): Word =
    if !word.tpe.isProcType then return word

    val procType = word.tpe.asProcType

    val isParameterlessCall = procType.paramCount == 0

    if isParameterlessCall then
      // Don't auto-apply Unit-returning functions — require explicit ()
      val defn = summon[Definitions]
      val isPass = word match
        case Ident(sym) if sym == defn.jo_pass => true
        case _ => false

      if procType.resultType.isUnitType && !isPass then
        Reporter.error("Unit-returning function must be called with explicit `()`", word.pos)

      val fun =
        if procType.tparams.isEmpty then word
        else TreeOps.instantiatePoly(procType, word)

      val procType2 = fun.tpe.asProcType
      val resType = procType2.resultType

      // Constrain result type
      Inference.conditionalInstantiate(resType, targetType)

      Autos.resolve(fun, Nil, word.span, summon[Config])

    else
      word

  def adapt(word: Word, targetType: TargetType)
      (using defn: Definitions, sc: Scope, rp: Reporter, so: Source, tvars: TypeVars, config: Config)
  : Word = Debug.trace("Adapting " + word.show + ", tt = " + targetType.show, (_: Word).show, enable = false):
    val defn = summon[Definitions]

    targetType match
      case TargetType.Unknown =>
        // Don't widen if the target type is unknown
        word

      case TargetType.ExprItem =>
        adaptParameterless(word, targetType)

      case TargetType.VoidType =>
        val word2 = adaptParameterless(word, targetType)
        if word2.tpe.isVoidType then
          word2
        else if word2.tpe.isValueType then
          if !canSilentDrop(word2) then
            Reporter.warn(s"value of type ${word2.tpe.show} is silently dropped; use `val _ = ...` to make the intent explicit", word2.pos)
          word2.dropValue
        else
          checkValueType(word2)
          word

      case TargetType.ValueType =>
        val word2 = adaptParameterless(word, targetType)
        if word2.tpe.isVoidType then
          val unit = unitValue(word2.span.endPoint)
          Block(word2 :: unit :: Nil)(word2.span)
        else
          checkValueType(word2)
          word2

      case TargetType.Known(tpe) =>
        val word2 = adaptParameterless(word, targetType)

        // Must choose either inference or adapation, not both
        if word2.tpe.isFullyInstantiated then

          // Unit adaptation: target accepts Unit but value doesn't conform directly.
          // Warn if the dropped value is a union type, then drop it and append unit.
          if !Subtyping.conforms(word2.tpe, tpe) && Subtyping.conforms(tpe, defn.UnitType) && (word2.tpe.isValueType || word2.tpe.isVoidType) then
            if !canSilentDrop(word2) then
              Reporter.warn(s"value of type ${word2.tpe.show} is silently dropped; use `val _ = ...` to make the intent explicit", word2.pos)
            val unit = unitValue(word2.span.endPoint)
            return Block(word2.ensureDropValue :: unit :: Nil)(word2.span)

          try
            val adapters =
              if tpe.isVararg then
                val elementType = tpe.stripVarargs
                Adaptation.createVarargSpliceAdapters(elementType.adapters, sc.owner, sc)
              else
                Adaptation.createSimpleAdapters(tpe.adapters, sc.owner, sc)

            Adaptation.adapt(word2, tpe, adapters)

          catch case ex: Adaptation.AdaptionFailure =>
            // Better message for vararg splices
            val targetType =
              if tpe.isVararg then AppliedType(defn.List_type, tpe.stripVarargs :: Nil)
              else tpe

            val trialsMsg = Adaptation.formatTrials(ex.trials)
            Reporter.error(s"Expect type ${targetType.show}, found = ${word2.tpe.widen.show}${trialsMsg}", word2.pos)
            Encoded(Block(Nil)(word2.span))(tpe)

        else
          if tvars.tryOrRevert { Subtyping.conforms(word2.tpe, tpe) } then
            word2
          else
            Reporter.error(s"Expect type ${tpe.show}, found = ${word2.tpe.show}", word2.pos)
            errorWord(word2.span)

      case TargetType.Member =>
        adaptParameterless(word, targetType)

      case TargetType.Call | TargetType.TypeApply | _: TargetType.LambdaType =>
        // These target types are just for controlling adaptation or for inference only.
        word
    end match
