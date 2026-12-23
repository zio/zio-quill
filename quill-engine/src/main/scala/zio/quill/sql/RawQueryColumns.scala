package zio.quill.context.sql

import zio.quill.NamingStrategy
import zio.quill.ast.{Ast, Infix, Map}
import zio.quill.quat.Quat
import zio.quill.util.Messages.fail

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
 * with leaves of unknown type. Fails if two leaves map to the same column
 * (compared case-insensitively, like the lookup), e.g. two fields of the same
 * nested case class type, since they can't be told apart by name.
 */
object RawQueryColumns {

  def apply(normalizedAst: Ast, naming: NamingStrategy): Option[List[String]] =
    topLevelInfix(normalizedAst).flatMap { infix =>
      infix.quat match {
        case p: Quat.Product if !isTuple(p) =>
          leaves(p, Nil).map { leaves =>
            val columns = leaves.map { case (path, name) => (path, unquote(naming.column(name))) }
            requireDistinct(p, columns)
            columns.map(_._2)
          }
        case _ => None
      }
    }

  private def requireDistinct(p: Quat.Product, columns: List[(List[String], String)]): Unit = {
    val clashes =
      columns.map(_._2).distinct.map(name => columns.filter(_._2.equalsIgnoreCase(name))).filter(_.size > 1).distinct
    if (clashes.nonEmpty)
      fail(
        s"Can't decode the raw query's result into ${p.name} by column name because several fields read the same column: " +
          clashes.map(c => c.map(_._1.mkString(".")).mkString(", ") + s" (`${c.head._2}`)").mkString("; ")
      )
  }

  // Mirrors SqlQueryApply: a transparent map `map(x => x)` around the infix keeps it top-level
  private[quill] def topLevelInfix(ast: Ast): Option[Infix] =
    ast match {
      case Map(q, a, b) if a == b => topLevelInfix(q)
      case infix: Infix           => Some(infix)
      case _                      => None
    }

  private def isTuple(p: Quat.Product): Boolean =
    p.name.matches("Tuple[0-9]+") &&
      p.fields.keysIterator.zipWithIndex.forall { case (f, i) => f == s"_${i + 1}" }

  // The leaves' paths from the top-level case class, and their names
  private def leaves(p: Quat.Product, path: List[String]): Option[List[(List[String], String)]] =
    p.fields.toList.foldLeft(Option(List.empty[(List[String], String)])) {
      case (Some(acc), (name, nested: Quat.Product))                                    => leaves(nested, path :+ name).map(acc ++ _)
      case (Some(acc), (name, Quat.Value | Quat.BooleanValue | Quat.BooleanExpression)) =>
        Some(acc :+ ((path :+ name, name)))
      case _ => None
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
