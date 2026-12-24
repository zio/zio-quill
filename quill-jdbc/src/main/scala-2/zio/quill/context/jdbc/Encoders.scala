package zio.quill.context.jdbc

import java.sql.{Date, Timestamp, Types}
import java.time.temporal.TemporalField
import java.time.{Instant, LocalDate, LocalDateTime, LocalTime, OffsetDateTime, OffsetTime, ZoneOffset, ZonedDateTime}
import java.util.Calendar
import java.{sql, util}

case class JdbcType(code: Int, name: Option[String] = None)

trait Encoders {
  this: JdbcContextTypes[_, _] =>

  type Encoder[T] = JdbcEncoder[T]

  case class JdbcEncoder[T](sqlType: Int, encoder: BaseEncoder[T], nullType: Option[String] = None)
      extends BaseEncoder[T] {
    override def apply(index: Index, value: T, row: PrepareRow, session: Session) =
      encoder(index + 1, value, row, session)
  }

  def encoder[T](jdbcType: JdbcType)(f: (Index, T, PrepareRow) => Unit): Encoder[T] =
    JdbcEncoder(
      jdbcType.code,
      (index: Index, value: T, row: PrepareRow, session: Session) => {
        f(index, value, row)
        row
      },
      jdbcType.name
    )

  implicit def mappedEncoder[I, O](implicit mapped: MappedEncoding[I, O], e: Encoder[O]): Encoder[I] =
    JdbcEncoder(e.sqlType, mappedBaseEncoder(mapped, e.encoder), e.nullType)

  implicit def optionEncoder[T](implicit d: Encoder[T]): Encoder[Option[T]] =
    JdbcEncoder(
      d.sqlType,
      (index, value, row, session) =>
        value match {
          case Some(v) => d.encoder(index, v, row, session)
          case None    =>
            row.setNull(index, d.sqlType, d.nullType.orNull)
            row
        },
      d.nullType
    )

  protected def jdbcTypeOfDate      = JdbcType(Types.DATE)
  protected def jdbcTypeOfTime      = JdbcType(Types.TIME)
  protected def jdbcTypeOfTimestamp = JdbcType(Types.TIMESTAMP)

  implicit val sqlDateEncoder: Encoder[java.sql.Date] =
    encoder(jdbcTypeOfDate) { (index, value, row) => row.setDate(index, value) }
  implicit val sqlTimeEncoder: Encoder[java.sql.Time] =
    encoder(jdbcTypeOfTime) { (index, value, row) => row.setTime(index, value) }
  implicit val sqlTimestampEncoder: Encoder[java.sql.Timestamp] =
    encoder(jdbcTypeOfTimestamp) { (index, value, row) => row.setTimestamp(index, value) }

  implicit val stringEncoder: Encoder[String]         = encoder(JdbcType(Types.VARCHAR)) { (index, value, row) => row.setString(index, value) }
  implicit val bigDecimalEncoder: Encoder[BigDecimal] =
    encoder(JdbcType(Types.NUMERIC)) { (index, value, row) => row.setBigDecimal(index, value.bigDecimal) }
  implicit val byteEncoder: Encoder[Byte]             = encoder(JdbcType(Types.TINYINT)) { (index, value, row) => row.setByte(index, value) }
  implicit val shortEncoder: Encoder[Short]           = encoder(JdbcType(Types.SMALLINT)) { (index, value, row) => row.setShort(index, value) }
  implicit val intEncoder: Encoder[Int]               = encoder(JdbcType(Types.INTEGER)) { (index, value, row) => row.setInt(index, value) }
  implicit val longEncoder: Encoder[Long]             = encoder(JdbcType(Types.BIGINT)) { (index, value, row) => row.setLong(index, value) }
  implicit val floatEncoder: Encoder[Float]           = encoder(JdbcType(Types.FLOAT)) { (index, value, row) => row.setFloat(index, value) }
  implicit val doubleEncoder: Encoder[Double]         = encoder(JdbcType(Types.DOUBLE)) { (index, value, row) => row.setDouble(index, value) }
  implicit val byteArrayEncoder: Encoder[Array[Byte]] = encoder(JdbcType(Types.VARBINARY)) { (index, value, row) => row.setBytes(index, value) }
  implicit val dateEncoder: Encoder[util.Date]        =
    encoder(jdbcTypeOfTimestamp) { (index, value, row) =>
      row.setTimestamp(index, new sql.Timestamp(value.getTime), Calendar.getInstance(dateTimeZone))
    }
}

trait BasicTimeEncoders { self: Encoders =>
  implicit val localDateEncoder: Encoder[LocalDate] =
    encoder(JdbcType(Types.DATE)) { (index, value, row) => row.setDate(index, java.sql.Date.valueOf(value)) }
  implicit val localTimeEncoder: Encoder[LocalTime] =
    encoder(JdbcType(Types.TIME)) { (index, value, row) => row.setTime(index, java.sql.Time.valueOf(value)) }
  implicit val localDateTimeEncoder: Encoder[LocalDateTime] =
    encoder(JdbcType(Types.TIMESTAMP)) { (index, value, row) => row.setTimestamp(index, java.sql.Timestamp.valueOf(value)) }

  implicit val zonedDateTimeEncoder: Encoder[ZonedDateTime] =
    encoder(JdbcType(Types.TIMESTAMP_WITH_TIMEZONE)) { (index, value, row) => row.setTimestamp(index, Timestamp.from(value.toInstant)) }
  implicit val instantEncoder: Encoder[Instant] =
    encoder(JdbcType(Types.TIMESTAMP_WITH_TIMEZONE)) { (index, value, row) => row.setTimestamp(index, Timestamp.from(value)) }

  implicit val offsetTimeEncoder: Encoder[OffsetTime] =
    encoder(JdbcType(Types.TIME)) { (index, value, row) => row.setTime(index, java.sql.Time.valueOf(value.withOffsetSameInstant(ZoneOffset.UTC).toLocalTime)) }
  implicit val offsetDateTimeEncoder: Encoder[OffsetDateTime] =
    encoder(JdbcType(Types.TIMESTAMP_WITH_TIMEZONE)) { (index, value, row) => row.setTimestamp(index, java.sql.Timestamp.from(value.toInstant)) }
}

/**
 * Encoders for reasonably implemented JDBC contexts that meet the 4.2
 * specification
 */
trait ObjectGenericTimeEncoders { self: Encoders =>
  protected def jdbcTypeOfLocalDate     = JdbcType(Types.DATE)
  protected def jdbcTypeOfLocalTime     = JdbcType(Types.TIME)
  protected def jdbcTypeOfLocalDateTime = JdbcType(Types.TIMESTAMP)
  protected def jdbcTypeOfZonedDateTime = JdbcType(Types.TIMESTAMP_WITH_TIMEZONE)

  protected def jdbcEncodeInstant(value: Instant): Any = value.atOffset(ZoneOffset.UTC)
  protected def jdbcTypeOfInstant                      = JdbcType(Types.TIMESTAMP_WITH_TIMEZONE)
  protected def jdbcTypeOfOffsetTime                   = JdbcType(Types.TIME_WITH_TIMEZONE)
  protected def jdbcTypeOfOffsetDateTime               = JdbcType(Types.TIMESTAMP_WITH_TIMEZONE)

  implicit val localDateEncoder: Encoder[LocalDate] =
    encoder(jdbcTypeOfLocalDate) { (index, value, row) => row.setObject(index, value, jdbcTypeOfLocalDate.code) }
  implicit val localTimeEncoder: Encoder[LocalTime] =
    encoder(jdbcTypeOfLocalTime) { (index, value, row) => row.setObject(index, value, jdbcTypeOfLocalTime.code) }
  implicit val localDateTimeEncoder: Encoder[LocalDateTime] =
    encoder(jdbcTypeOfLocalDateTime) { (index, value, row) => row.setObject(index, value, jdbcTypeOfLocalDateTime.code) }

  implicit val zonedDateTimeEncoder: Encoder[ZonedDateTime] =
    encoder(jdbcTypeOfZonedDateTime) { (index, value, row) => row.setObject(index, value.toOffsetDateTime, jdbcTypeOfZonedDateTime.code) }
  implicit val instantEncoder: Encoder[Instant] =
    encoder(jdbcTypeOfInstant) { (index, value, row) => row.setObject(index, jdbcEncodeInstant(value), jdbcTypeOfInstant.code) }

  implicit val offsetTimeEncoder: Encoder[OffsetTime] =
    encoder(jdbcTypeOfOffsetTime) { (index, value, row) => row.setObject(index, value, jdbcTypeOfOffsetTime.code) }
  implicit val offsetDateTimeEncoder: Encoder[OffsetDateTime] =
    encoder(jdbcTypeOfOffsetDateTime) { (index, value, row) => row.setObject(index, value, jdbcTypeOfOffsetDateTime.code) }
}
