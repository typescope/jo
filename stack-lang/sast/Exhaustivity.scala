package sast

import Trees.*
import Types.*
import Symbols.*

import SeqPattern.Size

import common.Debug

object Exhaustivity:
  enum Space:
    case EmptySpace
    case TypeSpace(tpe: Type)
    case PredSpace(pred: Symbol, tpe: ProcType, args: List[Space])
    case PartialSpace(space: Space)
    case SeqSpace(tpe: Type, size: Size)
    case UnionSpace(spaces: Seq[Space])

    def show(using Definitions): String = Exhaustivity.show(this)

  def UnionSpace(spaces: Seq[Space]): Space =
    val nonEmpty = spaces.filter(s => !isEmpty(s))
    val res = nonEmpty.sizeCompare(1)
    if res < 0 then Space.EmptySpace
    else if res == 0 then nonEmpty.head
    else Space.UnionSpace(nonEmpty)

  import Space.*

  def show(space: Space)(using Definitions): String =
    space match
      case EmptySpace => "Empty"

      case TypeSpace(tpe) =>
        tpe.show

      case SeqSpace(tp, size) =>
        tp.show + " of " + size.toString

      case PartialSpace(space) =>
        show(space)

      case PredSpace(pred, tpe, args) =>
        val argsText =
          if args.isEmpty then ""
          else args.map(show).mkString("(", ", ", ")")

        pred.name + argsText

      case UnionSpace(spaces) =>
        spaces.map(show).mkString(", ")

  def flatten(space: Space): Seq[Space] =
    space match
      case EmptySpace => Nil

      case _: TypeSpace => space :: Nil

      case PartialSpace(space) => space :: Nil

      case _: SeqSpace => space :: Nil

      case PredSpace(pred, tpe, args) =>
        if args.exists(isEmpty) then
          Nil
        else
          space :: Nil

      case UnionSpace(spaces) =>
        spaces.flatMap(flatten)

  /** Whether the pattern always succeeds for the type it was checked against. */
  def isIrrefutable(pat: Pattern, inputType: Type)(using defn: Definitions): Boolean =
    pat match
      case BindPattern(_, nested) => isIrrefutable(nested, inputType)

      case TypePattern(tpt, nested) =>
        Subtyping.isEqualType(tpt.tpe, inputType) && isIrrefutable(nested, tpt.tpe)

      case WildcardPattern() => true

      case seqPat: SeqPattern =>
        seqPat.totalSize == Size.GreatEq(0) && atomsIrrefutable(seqPat, inputType)

      case ValuePattern(value) => false

      case app @ ApplyPattern(pred, nested) =>
        assert(pred.tpe.isProcType, pred.tpe)
        !pred.tpe.asProcType.resultType.isPartial
        && Subtyping.isEqualType(app.refinedType(inputType), inputType)
        && nested.zip(pred.tpe.asProcType.paramTypes).forall: (pat, paramType) =>
          isIrrefutable(pat, paramType)

      case _: OrPattern => false

      case AndPattern(lhs, rhs) => isIrrefutable(lhs, inputType) && isIrrefutable(rhs, inputType)

      case _: NotPattern => false

      case GuardPattern(guard) => isIrrefutable(guard)

      case AssignPattern(_) => true

  def isIrrefutable(word: Word)(using defn: Definitions): Boolean =
    word match
      case IsExpr(expr, pat) =>
        isIrrefutable(pat, expr.tpe.widen) && Subtyping.conforms(expr.tpe, pat.refinedType(expr.tpe.widen))

      case Apply(Select(lhs, "&&"), rhs :: Nil, Nil) if lhs.tpe.isBoolType =>
        isIrrefutable(lhs) && isIrrefutable(rhs)

      case _ => false


  /** Check element constraints; sequence length is handled separately. */
  private def atomsIrrefutable(pat: SeqPattern, inputType: Type)(using Definitions): Boolean =
    // Sequence elements are typed against the instantiated get method's result.
    lazy val itemType =
      TypeOps.instantiateExtensionReceiver(inputType.termMember("get").asProcType, inputType).resultType

    pat.patterns.forall:
      case AtomPattern(pat) => isIrrefutable(pat, itemType)
      case RepeatPattern(_, _) => true

  /** Project coverage relative to the type the pattern was checked against. */
  def project(pattern: Pattern, inputType: Type)(using defn: Definitions): Space =
    pattern match
      case BindPattern(id, nested) => project(nested, inputType)

      case TypePattern(tpt, nested) => project(nested, tpt.tpe)

      case WildcardPattern() => TypeSpace(inputType)

      case seqPat: SeqPattern =>

        if atomsIrrefutable(seqPat, inputType) then
          SeqSpace(inputType, seqPat.totalSize)
        else
          PartialSpace(SeqSpace(inputType, seqPat.totalSize))

      case ValuePattern(value) =>
        value match
          case Literal(b: Constant.Bool) =>
            TypeSpace(ConstantType(b))

          case _ =>
            PartialSpace(TypeSpace(value.tpe))

      case app @ ApplyPattern(pred, nested) =>
        if pred.tpe.asProcType.resultType.isPartial then
          PartialSpace(TypeSpace(app.refinedType(inputType)))

        else
          if nested.isEmpty then TypeSpace(app.refinedType(inputType))
          else
            val spaces = nested.zip(pred.tpe.asProcType.paramTypes).map: (pat, paramType) =>
              project(pat, paramType)
            PredSpace(app.symbol, pred.tpe.asProcType, spaces)

      case OrPattern(lhs, rhs) =>
        UnionSpace(project(lhs, inputType) :: project(rhs, inputType) :: Nil)

      case AndPattern(lhs, rhs) =>
        if isIrrefutable(rhs, inputType) then project(lhs, inputType)
        else PartialSpace(project(lhs, inputType))

      case NotPattern(nested) =>
        val spaceNested = project(nested, inputType)

        // Subtracting a partial space removes nothing, so the complement of a
        // pattern with a partial part would wrongly cover the whole input.
        if containsPartial(spaceNested) then PartialSpace(TypeSpace(inputType))
        else subtract(TypeSpace(inputType), spaceNested)

      case GuardPattern(_) =>
        EmptySpace

      case AssignPattern(assignments) =>
        // Assignment pattern always matches (just binds values)
        TypeSpace(inputType)

  def subtract(s1: Space, s2: Space)(using defn: Definitions): Space = Debug.trace(s"subtract(${s1.show}, ${s2.show})", (_: Space).show, enable = false):
    (s1, s2) match
      case (_, EmptySpace) => s1
      case (EmptySpace, _) => s1

      case (PartialSpace(nested), _) => subtract(nested, s2)

      case (_, UnionSpace(spaces)) =>
        spaces.foldLeft(s1): (acc, s2) =>
          subtract(acc, s2)

      case (UnionSpace(spaces), _) =>
        val spacesRest = spaces.map(s1 => subtract(s1, s2))

        // Keep s1 itself when nothing changes, so callers can detect it with `eq`.
        if spacesRest.corresponds(spaces)(_ `eq` _) then s1
        else UnionSpace(spacesRest)

      case (TypeSpace(tp1), TypeSpace(tp2)) =>
        if Subtyping.conforms(tp1, tp2) then
          EmptySpace

        else if tp1.isUnionType then
          val unionType = tp1.asUnionType
          val spaces = LazyList.from(unionType.branches.map(TypeSpace.apply))
          val s1 = UnionSpace(spaces)
          subtract(s1, s2)

        else if tp2.isUnionType then
          val unionType = tp2.asUnionType
          val spaces = unionType.branches.map(TypeSpace.apply)
          val s2 = UnionSpace(spaces)
          subtract(s1, s2)

        // It's correct to not use subtyping here: otherwise a constant type `false` will loop
        else if tp1.dealias == defn.BoolType then
          val trueType = ConstantType(Constant.Bool(true))
          val falseType = ConstantType(Constant.Bool(false))
          val s1 = UnionSpace(TypeSpace(trueType) :: TypeSpace(falseType) :: Nil)
          subtract(s1, s2)

        else
          s1

      case (PredSpace(pred1, tp1, args1), PredSpace(pred2, tp2, args2)) =>
        if pred1 == pred2 && Subtyping.isEqualType(tp1, tp2) then
          assert(args1.size >= args2.size, s"args1.size = ${args1.size}, args2.size = ${args2.size}")

          val disjoint = args1.zip(args2).exists: (arg1, arg2) =>
            isDisjoint(arg1, arg2)

          if disjoint then
            s1
          else
            // P(a1, ..., an) - P(b1, ..., bn) = P(a1 - b1, a2, ..., an) | ... | P(a1, ..., an - bn)
            //
            // If some ai - bi leaves ai unchanged, its term is s1 itself and the union is s1.
            // Returning s1 avoids growing the union with copies of s1 at every case.
            val rests = LazyList.from(args1.zip(args2)).map: (arg1, arg2) =>
              arg1 -> subtract(arg1, arg2)

            if rests.exists((arg, rest) => rest `eq` arg) then
              s1
            else
              val spaces = rests.collect:
                case (arg1, rest) if !isEmpty(rest) =>
                  PredSpace(pred1, tp1, args1.map(arg => if arg `eq` arg1 then rest else arg))

              UnionSpace(spaces)

        else
          s1

      case (PredSpace(pred, procType, args), TypeSpace(tp)) =>
        if Subtyping.conforms(procType.resultType, tp) then
          EmptySpace

        else
          s1

      case (TypeSpace(tp), PredSpace(pred, procType, _)) =>
        if Subtyping.conforms(tp, procType.resultType) then
          val s1 = PredSpace(pred, procType, procType.params.map(param => TypeSpace(param.tpe)))
          subtract(s1, s2)

        else if tp.isUnionType then
          val unionType = tp.asUnionType
          val s1 = UnionSpace(unionType.branches.map(TypeSpace.apply))
          subtract(s1, s2)

        else
          s1

      // A partial pattern may fail for any value, so it removes nothing from a remainder.
      // The complement of a partial pattern is handled in `project` for `NotPattern`.
      case (TypeSpace(_), PartialSpace(TypeSpace(_))) =>
        s1

      case (SeqSpace(tp1, size1), SeqSpace(tp2, size2)) =>
        if Subtyping.conforms(tp1, tp2) then
          val rest = size1 - size2
          UnionSpace(rest.map(size => SeqSpace(tp1, size)))

        else
          s1

      case (TypeSpace(tp1), SeqSpace(tp2, size)) =>
        if Subtyping.conforms(tp1, tp2) then
          val s1 = SeqSpace(tp2, Size.GreatEq(0))
          subtract(s1, s2)

        else
          s1

      case (SeqSpace(tp1, size), TypeSpace(tp2)) =>
        if Subtyping.conforms(tp1, tp2) then EmptySpace else s1

      case _ => s1

  def isDisjoint(s1: Space, s2: Space)(using Definitions): Boolean = Debug.trace(s"isDisjoint(${s1.show}, ${s2.show})", enable = false):
    (s1, s2) match
      case (_, EmptySpace) => true
      case (EmptySpace, _) => true

      case (_, PartialSpace(s2)) => isDisjoint(s1, s2)
      case (PartialSpace(s1), _) => isDisjoint(s1, s2)

      case (_, UnionSpace(spaces)) =>
        spaces.forall: s2 =>
          isDisjoint(s1, s2)

      case (UnionSpace(spaces), _) =>
        spaces.forall: s1 =>
          isDisjoint(s1, s2)

      case (TypeSpace(tp1), TypeSpace(tp2)) =>
        if Subtyping.conforms(tp1, tp2) || Subtyping.conforms(tp2, tp1) then
          false

        else if tp1.isUnionType then
          val unionType = tp1.asUnionType
          unionType.branches.forall: tp1 =>
            isDisjoint(TypeSpace(tp1), s2)

        else if tp2.isUnionType then
          val unionType = tp2.asUnionType
          unionType.branches.forall: tp2 =>
            isDisjoint(s1, TypeSpace(tp2))

        else
          true

      case (PredSpace(pred1, procType1, args1), PredSpace(pred2, procType2, args2)) =>
        if pred1 == pred2 && Subtyping.isEqualType(procType1, procType2) then
          args1.zip(args2).exists: (arg1, arg2) =>
            isDisjoint(arg1, arg2)
        else
          val s1 = TypeSpace(procType1.resultType.stripPartial)
          val s2 = TypeSpace(procType2.resultType.stripPartial)
          isDisjoint(s1, s2)

      case (SeqSpace(tp1, size1), SeqSpace(tp2, size2)) =>
        if Subtyping.conforms(tp1, tp2) || Subtyping.conforms(tp2, tp1) then
          size1.isDisjoint(size2)

        else
          true

      case (_, SeqSpace(tp2, size)) =>
        val s2 = TypeSpace(tp2)
        isDisjoint(s1, s2)

      case (SeqSpace(tp1, size), _) =>
        val s1 = TypeSpace(tp1)
        isDisjoint(s1, s2)

      case (PredSpace(_, procType, _), _) =>
        val s1 = TypeSpace(procType.resultType.stripPartial)
        isDisjoint(s1, s2)

      case (_, PredSpace(_, procType, _)) =>
        val s2 = TypeSpace(procType.resultType.stripPartial)
        isDisjoint(s1, s2)

  def containsPartial(space: Space): Boolean =
    space match
      case _: PartialSpace => true
      case PredSpace(_, _, args) => args.exists(containsPartial)
      case UnionSpace(spaces) => spaces.exists(containsPartial)
      case _ => false

  def isEmpty(space: Space): Boolean =
    space match
      case EmptySpace => true

      case TypeSpace(tpe: Type) => false

      case _: SeqSpace => false

      case PredSpace(_, _, args) => args.exists(isEmpty)

      case UnionSpace(spaces) => spaces.forall(isEmpty)

      case PartialSpace(space) => isEmpty(space)
