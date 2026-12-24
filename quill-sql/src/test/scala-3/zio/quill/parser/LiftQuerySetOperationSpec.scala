package zio.quill.parser

import scala.compiletime.testing.typeCheckErrors
import zio.quill.Spec

class LiftQuerySetOperationSpec extends Spec {
  "isEmpty on liftQuery is rejected" in {
    val errors = typeCheckErrors("""
      import zio.quill.*
      val ctx = new SqlMirrorContext(PostgresDialect, Literal)
      import ctx.*
      case class Person(age: Int)
      val values = List(1, 2)
      ctx.run(query[Person].filter(p => liftQuery(values).isEmpty))
    """)
    errors.map(_.message) must contain(
      "`liftQuery(...).isEmpty` is not supported. Check the collection outside of the quotation instead, e.g. `lift(values.isEmpty)`."
    )
  }

  "nonEmpty on liftQuery is rejected" in {
    val errors = typeCheckErrors("""
      import zio.quill.*
      val ctx = new SqlMirrorContext(PostgresDialect, Literal)
      import ctx.*
      case class Person(age: Int)
      val values = List(1, 2)
      ctx.run(query[Person].filter(p => liftQuery(values).nonEmpty))
    """)
    errors.map(_.message) must contain(
      "`liftQuery(...).nonEmpty` is not supported. Check the collection outside of the quotation instead, e.g. `lift(values.nonEmpty)`."
    )
  }
}
