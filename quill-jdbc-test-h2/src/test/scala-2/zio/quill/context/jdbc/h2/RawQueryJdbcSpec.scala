package zio.quill.context.jdbc.h2

import zio.quill.Query
import zio.quill.base.Spec

class RawQueryJdbcSpec extends Spec {

  import testContext._

  case class Reordered(extraInfo: String, age: Int, lastName: String, firstName: String)
  case class FullName(firstName: String, lastName: String)
  case class Nested(age: Int, name: FullName)
  case class FirstNameAndAge(firstName: String, age: Int)
  case class Couple(her: FullName, him: FullName)

  "raw queries decode case classes by column name" - {
    "when SELECT * returns the columns in a different order than the case class" in {
      testContext.run(sql"SELECT * FROM (SELECT 'Alex' AS firstName, 'Jones' AS lastName, 60 AS age, 'foo' AS extraInfo) c".as[Query[Reordered]]) mustEqual
        List(Reordered("foo", 60, "Jones", "Alex"))
    }
    "with nested case classes" in {
      testContext.run(sql"SELECT 'Alex' AS firstName, 'Jones' AS lastName, 60 AS age".as[Query[Nested]]) mustEqual
        List(Nested(60, FullName("Alex", "Jones")))
    }
    "in dynamic queries" in {
      testContext.run(quote(sql"SELECT 60 AS age, 'Alex' AS firstName".as[Query[FirstNameAndAge]]).dynamic) mustEqual
        List(FirstNameAndAge("Alex", 60))
    }
    "unless the result has a column more than once" in {
      val e = intercept[IllegalStateException] {
        testContext.run(sql"SELECT 60 AS age, 'Alex' AS firstName, 'Jones' AS firstName".as[Query[FirstNameAndAge]])
      }
      e.getMessage must include("more than one column `firstName`")
    }
    "unless the result lacks a column" in {
      val e = intercept[IllegalStateException] {
        testContext.run(sql"SELECT 60 AS age".as[Query[FirstNameAndAge]])
      }
      e.getMessage must include("no column `firstName`")
    }
    "unless two fields require the same column" in {
      val e = intercept[IllegalStateException] {
        testContext.run(sql"SELECT 'Alex' AS firstName, 'Jones' AS lastName".as[Query[Couple]])
      }
      e.getMessage must include("her.firstName, him.firstName")
    }
  }

  "a custom QueryMeta keeps decoding by position even when field names clash" in {
    implicit val meta: QueryMeta[Couple] = new QueryMeta[Couple] {
      def expand                     = quote((q: Query[Couple]) => q)
      def extract: Extractor[Couple] = (row, _) =>
        Couple(FullName(row.getString(1), row.getString(2)), FullName(row.getString(3), row.getString(4)))
    }
    testContext.run(sql"SELECT 'A', 'B', 'C', 'D'".as[Query[Couple]]) mustEqual
      List(Couple(FullName("A", "B"), FullName("C", "D")))
  }

  "raw queries decode tuples by position" in {
    testContext.run(sql"SELECT 60 AS age, 'Alex' AS firstName".as[Query[(Int, String)]]) mustEqual
      List((60, "Alex"))
  }
}
