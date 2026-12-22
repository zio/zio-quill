package zio.quill.context.jdbc

import java.sql.{ Date, Timestamp, Types }
import java.time.{ LocalDate, LocalDateTime }
import java.util.{ Calendar, TimeZone }
import java.{ sql, util }

// Needed as an import in Protoquill but not in Scala2 Quill. Not sure why
import zio.quill.MappedEncoding

// Need to add this to extend EncodingDsl which now defines Encoder[T] and Decoder[T]
// in terms of GenericEncoder/GenericDecoder. Will need to add GenericEncoder to quill-core-portable
// and redefine encoders in this way to get cross-portability
import zio.quill.generic._
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.Instant
import java.time.OffsetTime
import java.time.ZoneOffset
import java.time.OffsetDateTime

case class JdbcType(code: Int, name: Option[String] = None)

trait Encoders extends EncodingDsl {
  this: JdbcContextTypes[_, _] =>

  // In Protoquill assuming indexes are Ints. Eventually need to generalize but not yet.
  // type Index = Int (Defined in JdbcRunContext)
  type Encoder[T] = JdbcEncoder[T]

  case class JdbcEncoder[T](sqlType: Int, encoder: EncoderMethod[T], nullType: Option[String] = None)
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

  override implicit def mappedEncoder[I, O](implicit mapped: MappedEncoding[I, O], e: Encoder[O]): Encoder[I] =
    JdbcEncoder(e.sqlType, mappedBaseEncoder(mapped, e.encoder), e.nullType)

  implicit def optionEncoder[T](implicit d: Encoder[T]): Encoder[Option[T]] =
    JdbcEncoder(
      d.sqlType,
      (index, value, row, session) =>
        value match {
          case Some(v) => d.encoder(index, v, row, session)
          case None =>
            row.setNull(index, d.sqlType, d.nullType.orNull)
            row
        },
      d.nullType
    )

  protected def jdbcTypeOfDate = JdbcType(Types.DATE)
  protected def jdbcTypeOfTime = JdbcType(Types.TIME)
  protected def jdbcTypeOfTimestamp = JdbcType(Types.TIMESTAMP)

  implicit val sqlDateEncoder: Encoder[java.sql.Date] =
    encoder(jdbcTypeOfDate) { (index, value, row) => row.setDate(index, value) }
  implicit val sqlTimeEncoder: Encoder[java.sql.Time] =
    encoder(jdbcTypeOfTime) { (index, value, row) => row.setTime(index, value) }
  implicit val sqlTimestampEncoder: Encoder[java.sql.Timestamp] =
    encoder(jdbcTypeOfTimestamp) { (index, value, row) => row.setTimestamp(index, value) }

  implicit val stringEncoder: Encoder[String] =
    encoder(JdbcType(Types.VARCHAR)) { (index, value, row) => row.setString(index, value) }
  implicit val nullEncoder: Encoder[Null] =
    encoder(JdbcType(Types.NULL)) { (index, value, row) => row.setNull(index, Types.NULL) }
  implicit val bigDecimalEncoder: Encoder[BigDecimal] =
    encoder(JdbcType(Types.NUMERIC)) { (index, value, row) => row.setBigDecimal(index, value.bigDecimal) }
  implicit val byteEncoder: Encoder[Byte] = encoder(JdbcType(Types.TINYINT)) { (index, value, row) => row.setByte(index, value) }
  implicit val shortEncoder: Encoder[Short] = encoder(JdbcType(Types.SMALLINT)) { (index, value, row) => row.setShort(index, value) }
  implicit val intEncoder: Encoder[Int] = encoder(JdbcType(Types.INTEGER)) { (index, value, row) => row.setInt(index, value) }
  implicit val longEncoder: Encoder[Long] = encoder(JdbcType(Types.BIGINT)) { (index, value, row) => row.setLong(index, value) }
  implicit val floatEncoder: Encoder[Float] = encoder(JdbcType(Types.FLOAT)) { (index, value, row) => row.setFloat(index, value) }
  implicit val doubleEncoder: Encoder[Double] = encoder(JdbcType(Types.DOUBLE)) { (index, value, row) => row.setDouble(index, value) }
  implicit val byteArrayEncoder: Encoder[Array[Byte]] = encoder(JdbcType(Types.VARBINARY)) { (index, value, row) => row.setBytes(index, value) }
  implicit val dateEncoder: Encoder[util.Date] =
    encoder(jdbcTypeOfTimestamp) { (index, value, row) =>
      row.setTimestamp(index, new sql.Timestamp(value.getTime), Calendar.getInstance(dateTimeZone))
    }

  // Pre-materialized Option encoders to short-circuit implicit search
  implicit val optionStringEncoder: Encoder[Option[String]] = optionEncoder[String]
  implicit val optionBigDecimalEncoder: Encoder[Option[BigDecimal]] = optionEncoder[BigDecimal]
  implicit val optionByteEncoder: Encoder[Option[Byte]] = optionEncoder[Byte]
  implicit val optionShortEncoder: Encoder[Option[Short]] = optionEncoder[Short]
  implicit val optionIntEncoder: Encoder[Option[Int]] = optionEncoder[Int]
  implicit val optionLongEncoder: Encoder[Option[Long]] = optionEncoder[Long]
  implicit val optionFloatEncoder: Encoder[Option[Float]] = optionEncoder[Float]
  implicit val optionDoubleEncoder: Encoder[Option[Double]] = optionEncoder[Double]
  implicit val optionByteArrayEncoder: Encoder[Option[Array[Byte]]] = optionEncoder[Array[Byte]]
  implicit val optionDateEncoder: Encoder[Option[util.Date]] = optionEncoder[util.Date]
  implicit val optionSqlDateEncoder: Encoder[Option[java.sql.Date]] = optionEncoder[java.sql.Date]
  implicit val optionSqlTimeEncoder: Encoder[Option[java.sql.Time]] = optionEncoder[java.sql.Time]
  implicit val optionSqlTimestampEncoder: Encoder[Option[java.sql.Timestamp]] = optionEncoder[java.sql.Timestamp]
}

trait BasicTimeEncoders extends Encoders {
  this: JdbcContextTypes[_, _] =>

  implicit val localDateEncoder: Encoder[LocalDate] =
    encoder(JdbcType(Types.DATE)) { (index, value, row) =>
      row.setDate(index, java.sql.Date.valueOf(value))
    }
  implicit val localTimeEncoder: Encoder[LocalTime] =
    encoder(JdbcType(Types.TIME)) { (index, value, row) =>
      row.setTime(index, java.sql.Time.valueOf(value))
    }
  implicit val localDateTimeEncoder: Encoder[LocalDateTime] =
    encoder(JdbcType(Types.TIMESTAMP)) { (index, value, row) =>
      row.setTimestamp(index, java.sql.Timestamp.valueOf(value))
    }

  implicit val zonedDateTimeEncoder: Encoder[ZonedDateTime] =
    encoder(JdbcType(Types.TIMESTAMP_WITH_TIMEZONE)) { (index, value, row) =>
      row.setTimestamp(index, Timestamp.from(value.toInstant))
    }
  implicit val instantEncoder: Encoder[Instant] =
    encoder(JdbcType(Types.TIMESTAMP_WITH_TIMEZONE)) { (index, value, row) =>
      row.setTimestamp(index, Timestamp.from(value))
    }

  implicit val offseTimeEncoder: Encoder[OffsetTime] =
    encoder(JdbcType(Types.TIME)) { (index, value, row) =>
      row.setTime(index, java.sql.Time.valueOf(value.withOffsetSameInstant(ZoneOffset.UTC).toLocalTime))
    }
  implicit val offseDateTimeEncoder: Encoder[OffsetDateTime] =
    encoder(JdbcType(Types.TIMESTAMP_WITH_TIMEZONE)) { (index, value, row) =>
      row.setTimestamp(index, java.sql.Timestamp.from(value.toInstant))
    }
}

/** Encoders for reasonably implemented JDBC contexts that meet the 4.2 specification */
trait ObjectGenericTimeEncoders extends Encoders {
  this: JdbcContextTypes[_, _] =>

  protected def jdbcTypeOfLocalDate = JdbcType(Types.DATE)
  protected def jdbcTypeOfLocalTime = JdbcType(Types.TIME)
  protected def jdbcTypeOfLocalDateTime = JdbcType(Types.TIMESTAMP)
  protected def jdbcTypeOfZonedDateTime = JdbcType(Types.TIMESTAMP_WITH_TIMEZONE)

  protected def jdbcEncodeInstant(value: Instant): Any = value.atOffset(ZoneOffset.UTC)
  protected def jdbcTypeOfInstant = JdbcType(Types.TIMESTAMP_WITH_TIMEZONE)
  protected def jdbcTypeOfOffsetTime = JdbcType(Types.TIME_WITH_TIMEZONE)
  protected def jdbcTypeOfOffsetDateTime = JdbcType(Types.TIMESTAMP_WITH_TIMEZONE)

  implicit val localDateEncoder: Encoder[LocalDate] =
    encoder(jdbcTypeOfLocalDate) { (index, value, row) =>
      row.setObject(index, value, jdbcTypeOfLocalDate.code)
    }
  implicit val localTimeEncoder: Encoder[LocalTime] =
    encoder(jdbcTypeOfLocalTime) { (index, value, row) =>
      row.setObject(index, value, jdbcTypeOfLocalTime.code)
    }
  implicit val localDateTimeEncoder: Encoder[LocalDateTime] =
    encoder(jdbcTypeOfLocalDateTime) { (index, value, row) =>
      row.setObject(index, value, jdbcTypeOfLocalDateTime.code)
    }

  implicit val zonedDateTimeEncoder: Encoder[ZonedDateTime] =
    encoder(jdbcTypeOfZonedDateTime) { (index, value, row) =>
      row.setObject(index, value.toOffsetDateTime, jdbcTypeOfZonedDateTime.code)
    }
  implicit val instantEncoder: Encoder[Instant] =
    encoder(jdbcTypeOfInstant) { (index, value, row) =>
      row.setObject(index, jdbcEncodeInstant(value), jdbcTypeOfInstant.code)
    }

  implicit val offseTimeEncoder: Encoder[OffsetTime] =
    encoder(jdbcTypeOfOffsetTime) { (index, value, row) =>
      row.setObject(index, value, jdbcTypeOfOffsetTime.code)
    }
  implicit val offseDateTimeEncoder: Encoder[OffsetDateTime] =
    encoder(jdbcTypeOfOffsetDateTime) { (index, value, row) =>
      row.setObject(index, value, jdbcTypeOfOffsetDateTime.code)
    }
}
