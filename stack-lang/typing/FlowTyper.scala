package typing

import ast.{ Trees => Ast }
import ast.Positions.*
import ast.Naming

import common.Debug
import common.OutOfBand

import sast.*
import sast.Trees.*
import reporting.Reporter
import reporting.Config

import Inference.TargetType

import scala.collection.mutable

/** Flow typer for conditional operator expressions
  *
  * The flow typing for patterns is implemented in PatternTyper.
  */
object FlowTyper:
  extension (word: Word)
    def adapt(config: Config)(using tt: TargetType, defn: Definitions, sc: FlowScope, rp: Reporter, so: Source, tvars: TypeVars): Word =
      // adaptation should not need flow scope
      given Scope = sc.outer
      given Config = config
      Checker.adapt(word, tt)

  def transformFlow(word: Ast.Word, namer: Namer)
      (using defn: Definitions, sc: FlowScope, rp: Reporter, so: Source, tt: TargetType, tvars: TypeVars, cs: ControlScope)
  : Word = Debug.trace(s"Flow typing ${word.show}, owner = ${sc.owner}, scope = ${sc.show}", (_: Word).show, enable = false):
    word match
      case isExpr: Ast.IsExpr =>
        namer.transformIsExpr(isExpr)

      case expr: Ast.Expr =>
        transformExpr(expr, namer)

      case infixCall: Ast.InfixOperatorCall =>
        transformInfixOperatorCall(infixCall, namer)

      case prefixCall: Ast.PrefixOperatorCall =>
        transformPrefixOperatorCall(prefixCall, namer)

      case Ast.Fence(phrase) =>
        transformFlow(phrase, namer)

      case _ =>
        given Scope = sc.fresh()
        namer.transform(word)

  def transformExpr(expr: Ast.Expr, namer: Namer)
      (using defn: Definitions, sc: FlowScope, rp: Reporter, so: Source, tt: TargetType, tvars: TypeVars, cs: ControlScope)
  : Word =

    expr.words match
       case word :: Nil =>
         return transformFlow(word, namer)

       case _ =>

    val head :: rest = expr.words: @unchecked

    val isOperatorExpr = expr.words.exists:
      case Ast.Ident(name) if Naming.isOperator(name) => true
      case _ => false

    val isPrecedenceExpr = isOperatorExpr && expr.words.exists:
      case Ast.Ident(name) if Naming.isOperator(name) =>
        ExprTyper.isPrecedenceOperator(name)

      case _ => false

    if isPrecedenceExpr then
      // precedence expression, infix operators only (prefix already bound in parser)
      val words = mutable.ListBuffer.from(expr.words)
      val word = parsePrecedenceExpr(words, -1)

      transformFlow(word, namer)

    else if isOperatorExpr then
      // No out flow propagation from current expression
      given Scope = sc.fresh()
      val handler = new ExprTyper.OperatorHandler[Ast.Word]:
        def infix(lhs: Ast.Word, binder: Ast.Ident, rhs: Ast.Word): Ast.Word =
          Ast.InfixOperatorCall(lhs, binder, rhs)(lhs.span | rhs.span)

        def error(span: Span): Ast.Word = Ast.Ident("...")(span)


      val words = mutable.ListBuffer.from(expr.words)
      val word = namer.exprTyper.parseOperatorExpr(words, handler)

      namer.transform(word)

    else
      // Completely disallow operators in shape expressions.
      //
      // The usage of precedence operators in operator expressions is forbidden
      // for the sake of readability.
      //
      // As a result, we force programmers to define custom operators:
      //
      // (1) Either they are precedence operators with the same precedence, or
      // (2) They cannot have precedence and may only used in operator expressions


      // No out flow propagation from current expression
      given Scope = sc.fresh()

      val wordTyped =
        head.getKeyOrUpdate(Namer.TypedWord):
          given TargetType = TargetType.ExprItem
          namer.transform(head)

      val tp = wordTyped.tpe
      val isVarargApply = tp.isProcType && tp.asProcType.hasVararg

      if tp.isLambdaType || isVarargApply then
        val app = Ast.Apply(head, rest)(head.span | rest.last.span)
        namer.transform(app)

      else
        namer.exprTyper.transformShapeExpr(expr)

  end transformExpr

  def transformPrefixOperatorCall(call: Ast.PrefixOperatorCall, namer: Namer)
      (using defn: Definitions, sc: FlowScope, rp: Reporter, so: Source, tt: TargetType, tvars: TypeVars, cs: ControlScope)
  : Word = Debug.trace(s"Flow typing ${call.show}, owner = ${sc.owner}, scope = ${sc.show}", (_: Word).show, enable = false):
    val Ast.PrefixOperatorCall(op, rhs) = call

    // `!` does not change bound variables
    val snapShot = sc.promotedSet()

    val rhsTyped =
      rhs.getKeyOrUpdate(Namer.TypedWord):
        given TargetType = TargetType.ValueType
        transformFlow(rhs, namer)

    val tp = rhsTyped.tpe

    if tp.isError then
      errorWord(call.span)

    else if tp.isBoolType && op.name == "!" then
      // `!` does not change bound variables
      sc.resetPromotedSet(snapShot)

      rhsTyped.select(Names.PrefixNot).adapt(namer.config)

    else
      val prefixOperatorMethod = Naming.prefixOperatorMethod(op.name)
      tp.getSelectableMember(prefixOperatorMethod) match
        case Some(tp) =>
          tp match
            case ref: Types.RefType => Checker.checkAccess(ref.symbol, sc.owner, call.span)
            case _ =>
          TreeOps.smartSelect(rhsTyped, prefixOperatorMethod, call.span).adapt(namer.config)

        case _ =>
          // Typing operator using outer scope
          //
          // Flow typing should not change operator semantics
          val opSym =
            given oob: OutOfBand = new OutOfBand
            val sym = sc.outer.resolveTerm(op.name, op.pos)
            if oob.hasKey(Scope.PrefixKey) then
              val message = "Unexpected prefix in typing operator " + op
              Reporter.error(message, op.pos)
              Reporter.abortInternal(message)

            sym

          val fun = Ident(opSym)(op.span)
          op.addKey(Namer.TypedWord, fun)

          given Scope = sc.fresh()
          val infixCall = Ast.InfixCall(Nil, op, rhs :: Nil)(call.span)
          namer.transformInfixCall(infixCall).adapt(namer.config)

  def transformInfixOperatorCall(call: Ast.InfixOperatorCall, namer: Namer)
      (using defn: Definitions, sc: FlowScope, rp: Reporter, so: Source, tt: TargetType, tvars: TypeVars, cs: ControlScope)
  : Word = Debug.trace(s"Flow typing ${call.show}, owner = ${sc.owner}, scope = ${sc.show}", (_: Word).show, enable = false):
    val Ast.InfixOperatorCall(lhs, op, rhs) = call

    // Snapshot for `&&`
    val snapShot = sc.promotedSet()

    val lhsTyped =
      lhs.getKeyOrUpdate(Namer.TypedWord):
        given TargetType = TargetType.ValueType
        transformFlow(lhs, namer)

    val tp = lhsTyped.tpe

    if tp.isError then
      errorWord(call.span)

    else if tp.isBoolType && op.name == "&&" then
      // Bound variables accumulate for `&&`
      // Flow typing side effects happen during transformFlow
      val rhsTyped =
        given TargetType = TargetType.Known(defn.BoolType)
        transformFlow(rhs, namer)

      lhsTyped.select(op.name).appliedTo(rhsTyped).adapt(namer.config)

    else if tp.isBoolType && op.name == "||" then
      // `||` must bind the same set of variables for both branches
      val setLHS = sc.resetPromotedSet(snapShot) -- snapShot

      // Flow typing side effects happen during transformFlow
      val rhsTyped =
        given TargetType = TargetType.Known(defn.BoolType)
        transformFlow(rhs, namer)

      val setRHS = sc.promotedSet() -- snapShot
      for sym <- setRHS if !setLHS.contains(sym) do sc.demote(sym)

      lhsTyped.select(op.name).appliedTo(rhsTyped).adapt(namer.config)

    else
      // Only `&&` and `||` pass on the variables bound in the left operand
      sc.resetPromotedSet(snapShot)

      val isDotlessMethodCall = tp.isValueType && {
        tp.getSelectableMember(op.name) match
          case Some(memType) => memType.isProcType
          case None => false
      }

      if isDotlessMethodCall then
        // No out flow from dotless call
        given Scope = sc.fresh()
        return namer.transformDotlessCall(call)

      if op.name == "!=" then
        // Without a != member, `a != b` is typed as `!(a == b)` when the
        // operand type has an == method, before any != in scope is considered.
        val hasEqualityMethod = tp.isValueType && {
          tp.getSelectableMember("==") match
            case Some(memType) => memType.isProcType
            case None => false
        }

        if hasEqualityMethod then
          // No out flow from dotless call
          given Scope = sc.fresh()

          val equalsOp = Ast.Ident("==")(op.span)
          val equality =
            given TargetType = TargetType.ValueType
            namer.transformDotlessCall(Ast.InfixOperatorCall(lhs, equalsOp, rhs)(call.span))

          if equality.tpe.isError then return errorWord(call.span)

          if !equality.tpe.isBoolType then
            Reporter.error(s"The equality method == required by != must return Bool, found = ${equality.tpe.show}", call.pos)
            return errorWord(call.span)

          return equality.select(Names.PrefixNot).adapt(namer.config)

        val inScope =
          given OutOfBand = new OutOfBand
          sc.outer.resolveTermOpt(op.name)

        if inScope.isEmpty then
          Reporter.error(s"Type ${tp.widen.show} has no equality method == required by !=", call.pos)
          return errorWord(call.span)

      // Typing operator using outer scope
      //
      // Flow typing should not change operator semantics
      val opSym =
        given oob: OutOfBand = new OutOfBand
        val sym = sc.outer.resolveTerm(op.name, op.pos)
        if oob.hasKey(Scope.PrefixKey) then
          val message = "Unexpected prefix in typing operator " + op
          Reporter.error(message, op.pos)
          Reporter.abortInternal(message)

        sym

      op.getKeyOrUpdate(Namer.TypedWord):
        Ident(opSym)(op.span)

      given Scope = sc.fresh()
      val infixCall = Ast.InfixCall(lhs :: Nil, op, rhs :: Nil)(call.span)
      namer.transformInfixCall(infixCall).adapt(namer.config)

  /** Form AST from the words with the limit precedence for precedence expression
    *
    * A precedence expression must only contain precedence operators. It is an
    * error to mix precedence operators and non-precedence operators.
    */
  private def parsePrecedenceExpr(words: mutable.ListBuffer[Ast.Word], precLimit: Int)(using rp: Reporter, so: Source): Ast.Word =
    // println("Parsing " + words + ", precedence = " + precLimit)
    val head = words.remove(0)

    def errorWord(span: Span): Ast.Word = Ast.Ident("...")(span)

    var res =
      head match
        case Ast.Ident(name) if Naming.isOperator(name) =>
          Reporter.error("A value expected here for precedence expression", head.pos)
          errorWord(head.span)

        case _ =>
          head


    var continue = true

    // a + b - c * 2

    while continue && words.nonEmpty do
      val word = words.remove(0)
      word match
        case op @ Ast.Ident(name) if Naming.isOperator(name) =>
          if !ExprTyper.isPrecedenceOperator(name) then
            Reporter.error(s"Mixing non-precedence infix operator in precedence expression is disallowed, operator = $name", op.pos)

          if words.isEmpty then
            continue = false
            Reporter.error(s"Rhs expected for the operator $name, found none", word.pos)

          else
            val precedence = ExprTyper.precedence(name)
            // infix
            if precedence > precLimit then
              val rhs = parsePrecedenceExpr(words, precedence)
              res = Ast.InfixOperatorCall(res, op, rhs)(res.span | rhs.span)

            else
              words.insert(0, word)
              continue = false

        case word =>
          continue = false
          words.clear()
          Reporter.error("An infix operator expected here for precedence expression", word.pos)
      end match
    end while

    res
  end parsePrecedenceExpr
