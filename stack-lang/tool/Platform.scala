package tool

/** Build-spec and package platform. */
enum Platform:
  case Pure
  case Python

  def value: String = this match
    case Pure   => "pure"
    case Python => "python"

  def target: Option[Target] = this match
    case Pure   => None
    case Python => Some(Target.Python)

object Platform:
  def parse(s: String): Option[Platform] = s match
    case "pure"   => Some(Pure)
    case "python" => Some(Python)
    case _        => None

  val all: List[Platform] = List(Pure, Python)
