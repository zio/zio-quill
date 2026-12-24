package zio.quill.context.jdbc

import java.sql.Types
import java.util.UUID

trait UUIDObjectEncoding {
  this: JdbcContextTypes[_, _] =>
  protected def jdbcTypeOfUuid            = JdbcType(Types.OTHER)
  implicit val uuidEncoder: Encoder[UUID] =
    encoder(jdbcTypeOfUuid) { (index, value, row) => row.setObject(index, value, jdbcTypeOfUuid.code) }
  implicit val uuidDecoder: Decoder[UUID] =
    decoder((index, row, conn) => UUID.fromString(row.getObject(index).toString))
}
