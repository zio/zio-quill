package zio.quill.context.jdbc

import java.sql.ResultSet
import zio.quill.util.Messages.fail

private[jdbc] object JdbcRawQueryColumns {
  def indexes(row: ResultSet, names: List[String]): Array[Int] = {
    val metadata = row.getMetaData
    val labels   = (1 to metadata.getColumnCount).map(metadata.getColumnLabel)
    val columns  = labels.zipWithIndex
    names.map { name =>
      columns.filter(_._1.equalsIgnoreCase(name)) match {
        // Decoders take zero-based indexes.
        case Seq((_, index)) => index
        case Seq()           =>
          fail(s"The query result has no column `$name` to decode. Result columns: ${labels.mkString(", ")}")
        case _ =>
          fail(
            s"The query result has more than one column `$name`, so it can't be decoded by name. " +
              s"Result columns: ${labels.mkString(", ")}"
          )
      }
    }.toArray
  }
}
