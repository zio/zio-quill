package zio.quill.context.jdbc

import zio.quill.{ NamingStrategy, ReturnAction }
import zio.quill.ReturnAction.{ ReturnColumns, ReturnNothing, ReturnRecord }
import zio.quill.context.{ Context, ExecutionInfo }
import zio.quill.context.sql.SqlContext
import zio.quill.context.sql.idiom.SqlIdiom
import zio.quill.util.ContextLogger

import java.sql.{ Connection, JDBCType, PreparedStatement, ResultSet, Statement }
import java.util.TimeZone

trait JdbcContextTypes[+Dialect <: SqlIdiom, +Naming <: NamingStrategy] extends Context[Dialect, Naming]
  with SqlContext[Dialect, Naming]
  with Encoders
  with Decoders {

  // Dotty doesn't like that this is defined in both Encoders and Decoders.
  // Makes us define it here in order to resolve the conflict.
  type Index = Int
  type PrepareRow = PreparedStatement
  type ResultRow = ResultSet
  type Session = Connection
  type Runner = Unit

  override type NullChecker = JdbcNullChecker
  class JdbcNullChecker extends BaseNullChecker {
    override def apply(index: Int, row: ResultSet): Boolean = {
      // Note that JDBC-rows are 1-indexed
      row.getObject(index + 1) == null
    }
  }
  implicit val nullChecker: JdbcNullChecker = new JdbcNullChecker()

  protected val dateTimeZone = TimeZone.getDefault

  override protected def rawQueryColumnLookup: Option[(ResultSet, List[String]) => Array[Int]] =
    Some(JdbcRawQueryColumns.indexes)

  /**
   * Parses instances of java.sql.Types to string form so it can be used in creation of sql arrays.
   * Some databases does not support each of generic types, hence it's welcome to override this method
   * and provide alternatives to non-existent types.
   *
   * @param intType one of java.sql.Types
   * @return JDBC type in string form
   */
  def parseJdbcType(intType: Int): String = JDBCType.valueOf(intType).getName
}
