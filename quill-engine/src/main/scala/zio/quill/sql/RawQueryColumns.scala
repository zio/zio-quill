package zio.quill.context.sql

import zio.quill.NamingStrategy
import zio.quill.ast.{Ast, Infix, Map}
import zio.quill.quat.Quat

/**
 * The columns a top-level raw query such as
 * `sql"SELECT * FROM person".as[Query[Person]]` has to return, in the order of
 * the case-class leaves. The raw SQL is passed through unchanged, so its column
 * order is whatever the user wrote (or the table's DDL order for `SELECT *`);
 * contexts that can look up result columns by name use these names to decode
 * such queries instead of decoding by position.
 *
 * These are the same names an outer projection `SELECT x.a, x.b FROM (<raw
 * sql>) AS x` would select: the leaf field names of the case class, nested case
 * classes flattened, with the naming strategy applied but without its quoting.
 *
 * Returns `None` for queries that aren't top-level raw queries, for values and
 * tuples (their column order is explicit in the raw SQL) and for case classes
 * with leaves of unknown type.
 */
object RawQueryColumns {

  def apply(normalizedAst: Ast, naming: NamingStrategy): Option[List[String]] =
    topLevelInfix(normalizedAst).flatMap { infix =>
      infix.quat match {
        case p: Quat.Product if !isTuple(p) => leaves(p).map(_.map(name => unquote(naming.column(name))))
        case _                              => None
      }
    }

  // Mirrors SqlQueryApply: a transparent map `map(x => x)` around the infix keeps it top-level
  private def topLevelInfix(ast: Ast): Option[Infix] =
    ast match {
      case Map(q, a, b) if a == b => topLevelInfix(q)
      case infix: Infix           => Some(infix)
      case _                      => None
    }

  private def isTuple(p: Quat.Product): Boolean =
    p.name.matches("Tuple[0-9]+") &&
      p.fields.keysIterator.zipWithIndex.forall { case (f, i) => f == s"_${i + 1}" }

  private def leaves(p: Quat.Product): Option[List[String]] =
    p.fields.toList.foldLeft(Option(List.empty[String])) {
      case (Some(acc), (_, nested: Quat.Product))                                       => leaves(nested).map(acc ++ _)
      case (Some(acc), (name, Quat.Value | Quat.BooleanValue | Quat.BooleanExpression)) => Some(acc :+ name)
      case _                                                                            => None
    }

  private def unquote(column: String): String =
    if (
      column.length >= 2 && (
        (column.head == '"' && column.last == '"') ||
          (column.head == '`' && column.last == '`') ||
          (column.head == '[' && column.last == ']')
      )
    ) column.substring(1, column.length - 1)
    else column
}
