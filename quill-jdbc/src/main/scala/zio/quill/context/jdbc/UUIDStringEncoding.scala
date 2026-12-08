package zio.quill.context.jdbc

import java.sql.Types
import java.util.UUID

trait UUIDStringEncoding {
  this: JdbcContextTypes[_, _] =>
  implicit val uuidEncoder: Encoder[UUID] =
    encoder(JdbcType(Types.VARCHAR)) { (index, value, row) => row.setString(index, value.toString) }
  implicit val uuidDecoder: Decoder[UUID] = decoder((index, row, conn) => UUID.fromString(row.getString(index)))
}
