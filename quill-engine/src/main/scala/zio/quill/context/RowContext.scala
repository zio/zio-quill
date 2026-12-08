package zio.quill.context

import zio.quill.ReturnAction
import zio.quill.ast.ScalarLift

trait RowContext {
  type PrepareRow
  type ResultRow

  protected val identityPrepare: Prepare           = (p: PrepareRow, _: Session) => (Nil, p)
  private val _identityExtractor: Extractor[Any]   = (rr: ResultRow, _: Session) => rr
  protected def identityExtractor[T]: Extractor[T] = _identityExtractor.asInstanceOf[Extractor[T]]

  case class BatchGroup(string: String, prepare: List[Prepare], liftings: List[List[ScalarLift]])
  case class BatchGroupReturning(string: String, returningBehavior: ReturnAction, prepare: List[Prepare], liftings: List[List[ScalarLift]])

  type Prepare      = (PrepareRow, Session) => (List[Any], PrepareRow)
  type Extractor[T] = (ResultRow, Session) => T
  type Session

  /**
   * The decoder indexes of the result columns with the given names, or `None`
   * if this context can't look up result columns by name, in which case they
   * are decoded by position.
   */
  protected def columnIndexes(row: ResultRow, names: List[String]): Option[Array[Int]] = None
}
