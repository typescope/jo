package sast

import Types.*
import Trees.*
import Symbols.*
import Denotations.*

import ast.Positions.*
import reporting.Config

import scala.collection.mutable

/**
 * Auto parameter resolution.
 *
 * This module resolves auto parameters for function calls by searching through
 * candidate lists. It supports:
 *
 * 1. Value candidates: Direct references to values/functions
 * 2. Member candidates: Type members that are eta-expanded
 */
object AutoResolution:
  /** Trace element to track resolution path and detect cycles */
  enum TraceElement:
    case ValueElement(sym: Symbol)
    case MemberElement(receiverType: Type, memberName: String)

  /** Failure reasons for auto resolution */
  enum FailureReason:
    case Cycle(trace: Vector[TraceElement])
    case TypeMismatch(found: Type, expected: Type)
    case TargetNotLambda(target: Type)
    case MemberNotFound(receiverType: Type, memberName: String)
    case MemberInvisible(member: Symbol, site: Symbol)
    case PolymorphicFunction(sym: Symbol)
    case UninstantiatedTypeVars(sym: Symbol)
    case NestedResolutionFailed

  /** Candidate types for auto resolution */
  enum Candidate:
    case ValueCandidate(sym: Symbol)
    case MemberCandidate(tp: Type, name: String)
    case LocalAutoCandidate(sym: Symbol)
    case IdentitySynthesis(tp: Type)

  /** For error reporting */
  enum SearchNode:
    case Choice(auto: Type, children: mutable.ArrayBuffer[Trial])
    case All(children: mutable.ArrayBuffer[Choice])
    case Trial(cand: Candidate, var next: All | Failure | Success.type)
    case Failure(reason: FailureReason)
    case Success

  def resolve(procType: ProcType, localAutos: List[Symbol], trace: Vector[TraceElement], all: SearchNode.All, owner: Symbol, span: Span)
      (using Definitions, Source, Config)
  : Option[List[Word]] =

    val autos = new mutable.ArrayBuffer[Word]

    val count = procType.autos.size
    var i = 0
    while i < count do
      val AutoInfo(name, autoInfo, cands) = procType.autos(i)

      val choice = new SearchNode.Choice(autoInfo, new mutable.ArrayBuffer)
      all.children += choice

      search(autoInfo, cands, localAutos, trace, choice, owner, span) match
        case Some(auto) => autos += auto

        case None =>
          return None
      end match
      i += 1
    end while

    Some(autos.toList)

  def findFirst[T, U](l: List[T])(op: T => Option[U]): Option[U] =
    var i = 0
    val count = l.size
    while i < count do
      val res = op(l(i))
      if res.nonEmpty then return res
      i += 1
    end while
    None

  def search
      (targetType: Type, cands: List[AutoCandidate], localAutos: List[Symbol],
        trace: Vector[TraceElement], choice: SearchNode.Choice, owner: Symbol, span: Span)
      (using defn: Definitions, source: Source, config: Config)
  : Option[Word] =

    // First, search local autos
    val res = findFirst(localAutos): sym =>
      // For local autos, track in the search tree with LocalAutoCandidate
      val trial = new SearchNode.Trial(Candidate.LocalAutoCandidate(sym), next = null)
      choice.children += trial
      tryValue(sym, targetType, trace, trial, owner, localAutos, span)


    if res.nonEmpty then return res

    // Then search through candidates
    val candRes = findFirst(cands): cand =>
      val searchCand = cand match
        case AutoCandidate.Value(sym) => Candidate.ValueCandidate(sym)
        case AutoCandidate.Member(tp, name) => Candidate.MemberCandidate(tp, name)

      val trial = new SearchNode.Trial(searchCand, next = null)
      choice.children += trial

      cand match
        case AutoCandidate.Value(sym) => tryValue(sym, targetType, trace, trial, owner, localAutos, span)
        case AutoCandidate.Member(tp, name) => tryMember(tp, name, targetType, trace, trial, owner, localAutos, span)

    if candRes.nonEmpty then return candRes

    // Last resort: try identity
    trySynthesizeIdentity(targetType, choice, owner, span)
      .orElse(trySynthesizeSourceLocation(targetType, span))

  def tryValue
      (sym: Symbol, targetType: Type, trace: Vector[TraceElement], trial: SearchNode.Trial, owner: Symbol, localAutos: List[Symbol], span: Span)
      (using Definitions, Source, Config)
  : Option[Word] =

    val tp = sym.tpe

    if tp.isProcType then
      val procType = tp.asProcType
      // Should never encounter. Change to assertion?
      if procType.isPolyType then
        trial.next = SearchNode.Failure(FailureReason.PolymorphicFunction(sym))
        return None

      if !Subtyping.conforms(procType.resultType, targetType) then
        trial.next = SearchNode.Failure(FailureReason.TypeMismatch(procType.resultType, targetType))
        return None

      if procType.autos.isEmpty then
        val call = Apply(Ident(sym)(span), args = Nil, autos = Nil)(span)
        trial.next = SearchNode.Success
        Some(call)
        
      else
        val loop = trace.exists:
          case TraceElement.ValueElement(s) => s == sym
          case _ => false

        // Check for cycles: if sym is already in trace, we have divergence
        if loop then
          trial.next = SearchNode.Failure(FailureReason.Cycle(trace))
          return None

        val all: SearchNode.All = SearchNode.All(new mutable.ArrayBuffer)
        trial.next = all
        // Recursive resolution with increased trace
        val newTrace = trace :+ TraceElement.ValueElement(sym)
        resolve(procType, localAutos, newTrace, all, owner, span) match
          case Some(resolvedAutos) =>
            val call = Apply(Ident(sym)(span), args = Nil, autos = resolvedAutos)(span)
            Some(call)
          case _ =>
            None


    else
      if Subtyping.conforms(tp, targetType) then
        trial.next = SearchNode.Success
        Some(Ident(sym)(span))
      else
        trial.next = SearchNode.Failure(FailureReason.TypeMismatch(tp, targetType))
        None

  def tryMember
      (receiverType: Type, name: String, targetType: Type, trace: Vector[TraceElement],
        trial: SearchNode.Trial, owner: Symbol, localAutos: List[Symbol], span: Span)
      (using defn: Definitions, so: Source, config: Config)
  : Option[Word] =

    // Check for cycles: if this member candidate is already in trace, we have divergence
    if trace.exists {
      case TraceElement.MemberElement(rt, mn) =>
        // Check if same member on same type
        mn == name && Subtyping.isEqualType(rt, receiverType)
      case _ => false
    } then
      trial.next = SearchNode.Failure(FailureReason.Cycle(trace))
      return None

    val isLambdaInterface = targetType.isLambdaInterface

    // Check if target is a LambdaType
    if !isLambdaInterface && !targetType.isLambdaType then
      trial.next = SearchNode.Failure(FailureReason.TargetNotLambda(targetType))
      return None

    val targetLambda =
      if isLambdaInterface then
        targetType.getLambdaInterfaceType match
          case Some(lambdaType) => lambdaType
          case None => throw new Exception("Lambda interface should have lambda type: " + targetType.show)

      else
        targetType.asLambdaType

    // Look up the member on the type
    receiverType.getSelectableMember(name) match
      case None =>
        trial.next = SearchNode.Failure(FailureReason.MemberNotFound(receiverType, name))
        None  // Member doesn't exist

      case Some(ref: RefType) if !ref.symbol.visibleIn(owner) =>
        trial.next = SearchNode.Failure(FailureReason.MemberInvisible(ref.symbol, owner))
        None

      case Some(memberType) =>
        // For member candidates, create an eta-expanded lambda
        // For [T].member with type (params) => ResultType
        // Eta-expansion gives: (receiver: T, params) => receiver.member(params)

        val resOpt =
          if memberType.isProcType then
            val sym = memberType.as[RefType].symbol
            if sym.isExtensionMethod then
              tryExtensionMember(sym, receiverType, name, targetLambda, trace, trial, owner, localAutos, span)
            else
              tryMethodMember(memberType.asProcType, receiverType, name, targetLambda, trace, trial, owner, localAutos, span)

          else
            // Simple value member - check conformance
            // For value members, check if target type is (T) => MemberType
            tryValueMember(memberType, receiverType, name, targetLambda, trial, owner, span)

        if isLambdaInterface then
          resOpt.flatMap: lambda =>
            Adaptation.adaptToLambdaInterface(lambda, targetType) match
              case None => throw new Exception("Unexpected error in adapting lambda interface " + targetType.show)
              case res => res

        else
          resOpt

  /** Create eta-expanded lambda for a regular (non-extension) method member candidate.
    *
    * For `[T].member` with type `(params) => ResultType`, create:
    *
    *     (receiver: T, params) => receiver.member(params, autos)
    */
  def tryMethodMember
      (procType: ProcType, receiverType: Type, memberName: String, targetLambda: LambdaType,
        trace: Vector[TraceElement], trial: SearchNode.Trial, owner: Symbol, localAutos: List[Symbol], span: Span)
      (using defn: Definitions, so: Source, config: Config)
  : Option[Word] =
    val lambdaParamTypes = receiverType :: procType.paramTypes

    val lambdaType = LambdaType(
      params = lambdaParamTypes,
      resultType = procType.resultType,
      // Take context parameters from the call site as the target expects
      receives = targetLambda.receives
    )

    if !Subtyping.conforms(lambdaType, targetLambda) then
      trial.next = SearchNode.Failure(FailureReason.TypeMismatch(lambdaType, targetLambda))
      return None

    val lambdaSym = TermSymbol.create("lambda", Flags.Fun | Flags.Synthetic, Visibility.Default, owner, span.toPos)

    // Resolve nested autos if present
    val resolvedAutos =
      if procType.autos.nonEmpty then
        val newTrace = trace :+ TraceElement.MemberElement(receiverType, memberName)
        val all: SearchNode.All = SearchNode.All(new mutable.ArrayBuffer)
        trial.next = all
        resolve(procType, localAutos, newTrace, all, lambdaSym, span) match
          case Some(autos) => autos
          case _ => return None
      else
        trial.next = SearchNode.Success
        Nil

    val lambda = TreeOps.createLambdaWithSymbol(lambdaSym, lambdaType, span): params =>
      val receiver = params.head
      val methodArgs = params.tail
      val member = Select(receiver, memberName)(span)
      Apply(member, methodArgs, resolvedAutos)(span)

    Some(lambda)

  /** Create eta-expanded lambda for an extension method member candidate.
    *
    * For extension method with type
    *
    *     (pre: T) [X, Y](params) => ResultType:
    *
    * Creates:
    *
    * (receiver: ReceiverType, params) => Ident(sym)[inferred](receiver, params, autos)
    *
    * The receiverType instantiates the extension's type parameters. It is an
    * error to have uninstantiated type parameters.
    */
  def tryExtensionMember
      (sym: Symbol, receiverType: Type, memberName: String, targetLambda: LambdaType,
        trace: Vector[TraceElement], trial: SearchNode.Trial, owner: Symbol, localAutos: List[Symbol], span: Span)
      (using defn: Definitions, so: Source, config: Config)
  : Option[Word] =
    val procType = sym.tpe.asProcType

    // Instantiate prefix type params (extension header params) by matching
    // receiverType against the pre-param type.
    //
    // The extension method checker ensures that the instantiation is successful
    val postProcType = TypeOps.instantiateExtensionReceiver(procType, receiverType)

    // No polymorphic lambdas
    if postProcType.tparamCount > 0 then
      trial.next = SearchNode.Failure(FailureReason.TypeMismatch(procType, targetLambda))
      return None

    // Build lambda type with instantiated types
    val lambdaParamTypes = receiverType :: postProcType.paramTypes
    val lambdaType = LambdaType(
      params = lambdaParamTypes,
      resultType = postProcType.resultType,
      // Take context parameters from the call site as the target expects
      receives = targetLambda.receives
    )

    if !Subtyping.conforms(lambdaType, targetLambda) then
      trial.next = SearchNode.Failure(FailureReason.TypeMismatch(lambdaType, targetLambda))
      return None

    val lambdaSym = TermSymbol.create("lambda", Flags.Fun | Flags.Synthetic, Visibility.Default, owner, span.toPos)

    // Resolve nested autos using instantiated proc type
    val resolvedAutos =
      if postProcType.autos.nonEmpty then
        val newTrace = trace :+ TraceElement.MemberElement(receiverType, memberName)
        val all: SearchNode.All = SearchNode.All(new mutable.ArrayBuffer)
        trial.next = all
        resolve(postProcType, localAutos, newTrace, all, lambdaSym, span) match
          case Some(autos) => autos
          case _ => return None
      else
        trial.next = SearchNode.Success
        Nil

    val lambda = TreeOps.createLambdaWithSymbol(lambdaSym, lambdaType, span): params =>
      val receiver = params.head
      val postArgs = params.tail
      val fun = TreeOps.smartSelect(receiver, sym.name, span)
      TreeOps.smartApply(fun, postArgs, resolvedAutos)(span)

    Some(lambda)

  /** Create eta-expanded lambda
    *
    * For [T].member with type ResultType
    * Creates: (receiver: T) => receiver.member
    */
  def tryValueMember
      (resultType: Type, receiverType: Type, memberName: String,
        targetLambda: LambdaType, trial: SearchNode.Trial, owner: Symbol, span: Span)
      (using defn: Definitions)
  : Option[Word] =

    // Create the lambda type for type checking (receiver => resultType)
    val lambdaType = LambdaType(
      params = receiverType :: Nil,
      resultType = resultType,
      // Take context parameters from the call site as the target expects
      receives = targetLambda.receives
    )

    if !Subtyping.conforms(lambdaType, targetLambda) then
      trial.next = SearchNode.Failure(FailureReason.TypeMismatch(lambdaType, targetLambda))
      return None

    // Create simple member access lambda: (receiver: T) => receiver.member
    val lambda = TreeOps.createLambda(lambdaType, owner, span): params =>
      // params(0) is the receiver
      val receiver = params.head
      Select(receiver, memberName)(span)

    trial.next = SearchNode.Success
    Some(lambda)

  /** Synthesize an identity function when the target type is T => T.
    *
    * If the target is a lambda type (T) => T or a lambda interface with
    * a single method of the form (T) => T, synthesize (x: T) => x.
    */
  def trySynthesizeIdentity
      (targetType: Type, choice: SearchNode.Choice, owner: Symbol, span: Span)
      (using defn: Definitions)
  : Option[Word] =
    val isLambdaIface = targetType.isLambdaInterface

    if !isLambdaIface && !targetType.isLambdaType then return None

    val lambdaType =
      if isLambdaIface then
        targetType.getLambdaInterfaceType match
          case Some(lt) => lt
          case None => return None
      else
        targetType.asLambdaType

    // Check shape: exactly one param, param type is subtype of result type
    if lambdaType.params.size != 1 then return None
    if !Subtyping.conforms(lambdaType.params.head, lambdaType.resultType) then return None

    val trial = new SearchNode.Trial(Candidate.IdentitySynthesis(targetType), next = null)
    choice.children += trial
    trial.next = SearchNode.Success

    val lambda = TreeOps.createLambda(lambdaType, owner, span): params =>
      params.head

    if isLambdaIface then
      Adaptation.adaptToLambdaInterface(lambda, targetType) match
        case None => None
        case res => res
    else
      Some(lambda)

  private def trySynthesizeSourceLocation(targetType: Type, span: Span)(using defn: Definitions, source: Source, config: Config): Option[Word] =
    if !Subtyping.isEqualType(targetType, StaticRef(defn.SourceLocation_class)) then return None

    Some(TreeOps.sourceLocation(span))

  /** Format search tree as error message */
  def formatSearchTree(all: AutoResolution.SearchNode.All, baseIndent: String = "")(using Definitions): String =
    val sb = new mutable.StringBuilder

    def formatCand(cand: Candidate): String = cand match
      case Candidate.ValueCandidate(sym) => sym.name
      case Candidate.MemberCandidate(tp, name) => s"[${tp.show}].$name"
      case Candidate.LocalAutoCandidate(sym) => s"(local: ${sym.name}: ${sym.tpe.show})"
      case Candidate.IdentitySynthesis(tp) => s"identity ${tp.show}"

    def formatFailureReason(reason: FailureReason): String = reason match
      case FailureReason.Cycle(trace) =>
        "cycle"

      case FailureReason.TypeMismatch(found, expected) =>
        s"type mismatch: found ${found.show}, expected ${expected.show}"

      case FailureReason.TargetNotLambda(target) =>
        s"target type not lambda type nor lambda interface:  ${target.show}"

      case FailureReason.MemberNotFound(receiverType, memberName) =>
        s"member $memberName not found on type ${receiverType.show}"

      case FailureReason.MemberInvisible(member, site) =>
        s"member ${member.name} is not visible in $site"

      case FailureReason.PolymorphicFunction(sym) =>
        s"polymorphic function ${sym.name} cannot be used as auto candidate"

      case FailureReason.UninstantiatedTypeVars(sym) =>
        s"extension method ${sym.name} has type parameters that cannot be inferred"

      case FailureReason.NestedResolutionFailed =>
        "nested auto resolution failed"

    def formatChoice(choice: SearchNode.Choice, indent: String): Unit =
      sb.append(s"${indent}? ${choice.auto.show}\n")
      if choice.children.nonEmpty then
        for trial <- choice.children do
          formatTrial(trial, indent)
      else
        sb.append(s"$indent  ✗ (no candidates)\n")

    def formatTrial(trial: SearchNode.Trial, indent: String): Unit =
      sb.append(s"$indent  → ${formatCand(trial.cand)}")
      trial.next match
        case AutoResolution.SearchNode.Success =>
          sb.append(" ✓\n")

        case SearchNode.Failure(reason) =>
          sb.append(s" ✗ ${formatFailureReason(reason)}\n")

        case all: SearchNode.All =>
          sb.append("\n")
          for choice <- all.children do
            formatChoice(choice, indent + "      ")

        case null =>
          sb.append(" ? (incomplete)\n")

    for choice <- all.children do
      formatChoice(choice, baseIndent)

    sb.toString
