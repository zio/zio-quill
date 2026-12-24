package zio.quill.context.jdbc

import java.sql.Types

trait BooleanObjectEncoding {
  this: JdbcContextTypes[_, _] =>

  implicit val booleanEncoder: Encoder[Boolean] = encoder(JdbcType(Types.BOOLEAN)) { (index, value, row) => row.setBoolean(index, value) }
  implicit val booleanDecoder: Decoder[Boolean] = decoder(_.getBoolean)
}
