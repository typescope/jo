package tool

/** Compilation and execution target. */
enum Target:
  case Python

  /** Compiler flag, e.g. `--python`. */
  def flag: String = this match
    case Python => "python"

  /** Output file extension. */
  def ext: String = this match
    case Python => ".py"

  /** Runtime interpreter command. */
  def interpreter: String = this match
    case Python => "python3"

object Target:
  def parse(s: String): Option[Target] = s match
    case "python" => Some(Python)
    case _        => None

  val all: List[Target] = List(Python)
