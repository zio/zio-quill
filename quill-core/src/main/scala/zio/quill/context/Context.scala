package zio.quill.context

import com.typesafe.scalalogging.Logger

import scala.language.higherKinds
import scala.language.experimental.macros
import zio.quill.dsl.CoreDsl
import zio.quill.util.ContextLogger
import zio.quill.util.Messages.fail

import java.io.Closeable
import scala.util.Try
import zio.quill.{Action, ActionReturning, BatchAction, NamingStrategy, Query, Quoted}

trait Context[+Idiom <: zio.quill.idiom.Idiom, +Naming <: NamingStrategy]
    extends RowContext
    with Closeable
    with CoreDsl {

  type Result[T]
  type RunQuerySingleResult[T]
  type RunQueryResult[T]
  type RunActionResult
  type RunActionReturningResult[T]
  type RunBatchActionResult
  type RunBatchActionReturningResult[T]
  type Session
  type Runner

  def probe(statement: String): Try[_]

  def idiom: Idiom
  def naming: Naming

  def run[T](quoted: Quoted[T]): Result[RunQuerySingleResult[T]] = macro QueryMacro.runQuerySingle[T]
  def run[T](quoted: Quoted[Query[T]]): Result[RunQueryResult[T]] = macro QueryMacro.runQuery[T]

  def run(quoted: Quoted[Action[_]]): Result[RunActionResult] = macro ActionMacro.runAction
  def run[T](quoted: Quoted[ActionReturning[_, List[T]]]): Result[RunActionReturningResult[List[T]]] =
    macro ActionMacro.runActionReturningMany[T]
  def run[T](quoted: Quoted[ActionReturning[_, T]]): Result[RunActionReturningResult[T]] =
    macro ActionMacro.runActionReturning[T]
  def run(quoted: Quoted[BatchAction[Action[_]]]): Result[RunBatchActionResult] = macro ActionMacro.runBatchAction
  def run(quoted: Quoted[BatchAction[Action[_]]], numRows: Int): Result[RunBatchActionResult] =
    macro ActionMacro.runBatchActionRows
  def run[T](quoted: Quoted[BatchAction[ActionReturning[_, T]]]): Result[RunBatchActionReturningResult[T]] =
    macro ActionMacro.runBatchActionReturning[T]
  def run[T](
    quoted: Quoted[BatchAction[ActionReturning[_, T]]],
    numRows: Int
  ): Result[RunBatchActionReturningResult[T]] = macro ActionMacro.runBatchActionReturningRows[T]

  protected def handleSingleResult[T](sql: String, list: List[T]) =
    list match {
      case Nil =>
        fail(s"Expected a single result from the query: `${sql}` but got a empty result-set!")
      case value :: Nil => value
      case other        =>
        zio.quill.log.ContextLog(
          s"Expected a single result from the query: `${sql}` but got: ${abbrevList(other)}. Only the 1st result will be returned!"
        )
        other.head
    }

  /**
   * The extractor for a query's results. Results of a raw query, whose column
   * order Quill doesn't control, are decoded by column name if both the context
   * and the `QueryMeta` support it, and by position otherwise.
   */
  def queryExtractor[T](meta: QueryMeta[T], rawQueryColumns: Option[List[String]]): Extractor[T] =
    (meta.extractFromColumns, rawQueryColumns) match {
      case (Some(extractFromColumns), Some(names)) =>
        // Resolve the names once per result set; JDBC passes the same ResultSet for every row.
        var resolvedFor: AnyRef     = null
        var extractor: Extractor[T] = null
        (row: ResultRow, session: Session) => {
          val current = row.asInstanceOf[AnyRef]
          if (extractor == null || (resolvedFor ne current)) {
            extractor = columnIndexes(row, names).map(extractFromColumns).getOrElse(meta.extract)
            resolvedFor = current
          }
          extractor(row, session)
        }
      case _ => meta.extract
    }

  private def abbrevList[T](list: List[T]) =
    if (list.length > 10)
      list.take(10).mkString("List(", ",", "...)")
    else
      list.toString()
}
