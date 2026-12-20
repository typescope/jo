package typing

import ast.{ Trees => Ast }
import ast.Positions.*

import sast.*
import sast.Trees.*
import sast.Types.*
import sast.Symbols.*
import sast.Denotations.*

import reporting.Reporter
import reporting.Config

import scala.collection.mutable

object Autos:
  def transformCandidates(candidates: List[Ast.AutoCandidate], autoType: Type, namer: Namer)
      (using defn: Definitions, sc: Scope, rp: Reporter, so: Source, ck: Checks)
  : List[AutoCandidate] =
    val trees = new mutable.ArrayBuffer[AutoCandidate]

    def checkTypeConform(valueType: Type, span: Span) =
      // instantiate type parameters with type vars and do subtype check
      given tvars: TypeVars = new UnificationSolver(defn.uniqs.unification.next())
      val map = new TypeOps.InstantiateTypeParam(span)
      val autoTypeFlex = map(autoType)(using ())
      if !Subtyping.conforms(valueType, autoTypeFlex) then
        Reporter.error(s"Auto candidate return type ${valueType.show} does not conform to auto type ${autoType.show}", span.toPos)

    for candidate <- candidates do
      candidate match
        case value @ Ast.AutoCandidate.Value(ref) =>
          namer.resolveQualid(ref, SymbolKind.Term) match
            case Some(sym) =>
              if sym.is(Flags.Fun) then
                // Candidate signatures can refer back to this auto parameter.
                // Validate them after the enclosing signatures are complete.
                Checks.add:
                  val candidateType = sym.tpe

                  if !candidateType.isError then
                    val procType = candidateType.asProcType

                    // Only auto parameters are allowed on candidate functions.
                    if procType.params.nonEmpty then
                      Reporter.error(s"Auto candidate must have no regular parameters, found ${procType.params.size} parameters", value.span.toPos)

                    else if procType.tparams.nonEmpty then
                      Reporter.error(s"Auto candidate cannot have type parameters, found ${procType.tparams.size} type parameters", value.span.toPos)

                    else
                      checkTypeConform(procType.resultType, value.span)

                trees += AutoCandidate.Value(sym)(value.span)

              else
                Reporter.error("A reference to a value candidate expected, found = " + sym.tpe.show, value.span.toPos)

            case None =>

        case member @ Ast.AutoCandidate.Member(tpt, memberName) =>
          val typedTpt =
              Checks.eager:
                namer.transformValueType(tpt, allowPackType = false)

          trees += AutoCandidate.Member(typedTpt.tpe, memberName)(member.span)
    end for

    // Check validity of candidates
    Checks.add { checkShadowing(trees.toList) }

    trees.toList

  /** Check for shadowed candidates - later candidates shadowed by earlier ones */
  def checkShadowing(candidates: List[AutoCandidate])
      (using defn: Definitions, rp: Reporter, so: Source)
  : Unit =
    var i = 0
    while i < candidates.size do
      val ci = candidates(i)

      var j = i + 1
      while j < candidates.size do
        val cj = candidates(j)

        (ci, cj) match
          case (AutoCandidate.Value(symI), AutoCandidate.Value(symJ)) =>
            // Value candidate shadowing value candidate
            // Check if typeJ conforms to typeI (making cj unreachable)
            val typeI = symI.tpe
            val typeJ = symJ.tpe
            if Subtyping.conforms(typeJ, typeI) then
              Reporter.error(
                s"Auto candidate $symJ is shadowed by the ealier candidate $symI\n" +
                s"- Shadowed candidate $symJ: ${typeJ.show}\n" +
                s"- Earlier candidate $symI: ${typeI.show}",
                cj.span.toPos
              )

          case (AutoCandidate.Member(tpI, nameI), AutoCandidate.Member(tpJ, nameJ)) =>
            // Member candidate shadowing member candidate
            // Same member name means they're redundant
            if nameI == nameJ && Subtyping.conforms(tpI, tpJ) then
              if Subtyping.conforms(tpJ, tpI) then
                Reporter.error(
                  s"Member candidate ${cj.show} appears multiple times in candidate list",
                  cj.span.toPos
                )
              else
                Reporter.error(
                  s"Member candidate ${cj.show} is shadowed by the ealier candidate ${ci.show}",
                  cj.span.toPos
                )


          case (AutoCandidate.Member(memberTpt, memberName), AutoCandidate.Value(symJ)) =>
            memberTpt.getSelectableMember(memberName) match
              case Some(tpI) =>
                 val tpJ = symJ.tpe.effectiveResultType
                 if Subtyping.conforms(tpI.effectiveResultType, tpJ) then
                    Reporter.error(
                      s"Member candidate ${cj.show} is shadowed by the ealier candidate ${ci.show}",
                      cj.span.toPos
                    )

              case None =>

          case (AutoCandidate.Value(_), AutoCandidate.Member(_, _)) =>
            // Value candidate before member candidate - this is OK
            // Value handles a closed type set, member handles an open type set

        j += 1
      end while
      i += 1
    end while

  def resolve(fun: Word, args: List[Word], span: Span, config: Config)
      (using defn: Definitions, source: Source, rp: Reporter, sc: Scope)
  : Word =
    val procType: ProcType = fun.tpe.asProcType
    val resultType = procType.resultType

    if procType.autos.isEmpty then return TreeOps.smartApply(fun, args, autos = Nil)(span)

    // Check the auto arguments and member candidate are fully initialized
    var fullyInstantiated = true
    for auto <- procType.autos do
      if !auto.tpe.isFullyInstantiated then
        fullyInstantiated = false
        Reporter.error("The auto type is not fully instantiated: " + auto.tpe.show, span.endPoint.toPos)

      for cand <- auto.candidates do
        cand match
          case AutoCandidate.Value(_) =>
          case AutoCandidate.Member(tp, _) =>
            if !tp.isFullyInstantiated then
              fullyInstantiated = false
              Reporter.error("The member candidate type is not fully instantiated: " + tp.show, span.toPos)
        end match

    if !fullyInstantiated then return dummyWord(resultType, span)

    val all = new AutoResolution.SearchNode.All(new mutable.ArrayBuffer)
    val localAutos = sc.collectLocalAutos
    given Config = config

    AutoResolution.resolve(procType, localAutos, Vector.empty[AutoResolution.TraceElement], all, sc.owner, span) match
      case Some(autos) =>
        TreeOps.smartApply(fun, args, autos)(span)

      case None =>
        val auto = all.children.last.auto
        val message = AutoResolution.formatSearchTree(all)
        Reporter.error(s"Failed to find auto of the type ${auto.show}\n" + message, span.toPos)
        dummyWord(resultType, span)
