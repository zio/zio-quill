package zio.quill.context.jdbc

import zio.quill.{NamingStrategy, ReturnAction}
import zio.quill.ReturnAction.{ReturnColumns, ReturnNothing, ReturnRecord}
import zio.quill.context.{Context, ExecutionInfo}
import zio.quill.context.sql.SqlContext
import zio.quill.context.sql.idiom.SqlIdiom
import zio.quill.util.ContextLogger
import zio.quill.util.Messages.fail

import java.sql.{Connection, JDBCType, PreparedStatement, ResultSet, Statement}
import java.util.TimeZone

trait JdbcContextTypes[+Dialect <: SqlIdiom, +Naming <: NamingStrategy]
    extends Context[Dialect, Naming]
    with SqlContext[Dialect, Naming]
    with Encoders
    with Decoders {

  type PrepareRow           = PreparedStatement
  type ResultRow            = ResultSet
  type Session              = Connection
  type Runner               = Unit
  override type NullChecker = JdbcNullChecker
  class JdbcNullChecker extends BaseNullChecker {
    override def apply(index: Int, row: ResultSet): Boolean =
      // Note that JDBC-rows are 1-indexed
      row.getObject(index + 1) == null
  }
  implicit val nullChecker: JdbcNullChecker = new JdbcNullChecker()

  val dateTimeZone = TimeZone.getDefault

  override protected def columnIndexes(row: ResultSet, names: List[String]): Option[Array[Int]] = {
    val metaData = row.getMetaData
    val labels   = (1 to metaData.getColumnCount).map(metaData.getColumnLabel)
    Some(names.map { name =>
      labels.zipWithIndex.filter(_._1.equalsIgnoreCase(name)) match {
        // Decoders take 0-based indexes
        case Seq((_, index)) => index
        case Seq()           =>
          fail(s"The query result has no column `$name` to decode. Result columns: ${labels.mkString(", ")}")
        case _ =>
          fail(
            s"The query result has more than one column `$name`, so it can't be decoded by name. " +
              s"Result columns: ${labels.mkString(", ")}"
          )
      }
    }.toArray)
  }

  /**
   * Parses instances of java.sql.Types to string form so it can be used in
   * creation of sql arrays. Some databases does not support each of generic
   * types, hence it's welcome to override this method and provide alternatives
   * to nonexistent types.
   *
   * @param intType
   *   one of java.sql.Types
   * @return
   *   JDBC type in string form
   */
  def parseJdbcType(intType: Int): String = JDBCType.valueOf(intType).getName
}
