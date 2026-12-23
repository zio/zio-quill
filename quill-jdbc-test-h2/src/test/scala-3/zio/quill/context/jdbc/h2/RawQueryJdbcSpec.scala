package zio.quill.context.jdbc.h2

import java.sql.ResultSet
import zio.quill.*
import zio.quill.generic.GenericColumnResolver

class RawQueryJdbcSpec extends Spec {

  import testContext.*

  case class Name(firstName: String, lastName: String)
  case class Person(name: Name, age: Option[Int])
  case class OptionalName(name: Option[Name], age: Int)
  case class Couple(her: Name, him: Name)

  inline def rawPerson = quote {
    sql"SELECT 60 AS age, 'Jones' AS lastName, 'Alex' AS firstName".as[Query[Person]]
  }

  "raw JDBC queries decode case classes by column name" - {
    val expected = List(Person(Name("Alex", "Jones"), Some(60)))

    "for static queries, including nested and optional fields" in {
      testContext.run(rawPerson) mustEqual expected
    }

    "for dynamic queries" in {
      val dynamic = rawPerson
      testContext.run(dynamic) mustEqual expected
    }

    "when checking whether a nested optional case class is null" in {
      testContext.run(
        sql"SELECT 60 AS age, CAST(NULL AS VARCHAR) AS lastName, CAST(NULL AS VARCHAR) AS firstName".as[Query[OptionalName]]
      ) mustEqual List(OptionalName(None, 60))
    }

    "unless two fields require the same column" in {
      val error = intercept[IllegalStateException] {
        testContext.run(sql"SELECT 'Alex' AS firstName, 'Jones' AS lastName".as[Query[Couple]])
      }
      error.getMessage must include("her.firstName, him.firstName")
    }
  }

  "raw JDBC queries decode tuples by position" in {
    testContext.run(sql"SELECT 60 AS age, 'Alex' AS firstName".as[Query[(Int, String)]]) mustEqual
      List((60, "Alex"))
  }

  "a custom QueryMeta keeps decoding by position even when field names clash" in {
    inline given QueryMeta[Couple, Couple] =
      queryMeta(quote { (q: Query[Couple]) => q })((couple: Couple) => couple)

    testContext.run(sql"SELECT 'A', 'B', 'C', 'D'".as[Query[Couple]]) mustEqual
      List(Couple(Name("A", "B"), Name("C", "D")))
  }

  "a custom column resolver keeps controlling the column names" in {
    given GenericColumnResolver[ResultSet] with {
      def apply(row: ResultSet, name: String): Int = row.findColumn(s"${name}_custom") - 1
    }

    testContext.run(sql"SELECT 'Jones' AS lastName_custom, 'Alex' AS firstName_custom".as[Query[Name]]) mustEqual
      List(Name("Alex", "Jones"))
  }
}
