package zio.quill.context.sql

import zio.quill._
import zio.quill.ast.Ast
import zio.quill.base.Spec
import zio.quill.context.ExecutionType

class RawQueryColumnsSpec extends Spec {

  import testContext._

  case class Name(first: String, last: String)
  case class Person(name: Name, age: Int, isActive: Boolean)
  case class Couple(her: Name, him: Name)
  case class Spelling(firstName: String, first_name: String)

  private def columns(ast: Ast, naming: NamingStrategy): Option[List[String]] = {
    val (normalized, _, _) =
      PostgresDialect.translate(ast, ast.quat, ExecutionType.Static, IdiomContext.Empty)(naming)
    PostgresDialect.rawQueryColumns(normalized)(naming)
  }

  "raw query returning a case class" - {
    val q = quote(sql"SELECT * FROM person".as[Query[Person]])

    "lists the leaf columns with the naming strategy applied" in {
      columns(q.ast, SnakeCase) mustEqual Some(List("first", "last", "age", "is_active"))
    }
    "leaves out the quoting of escaping naming strategies" in {
      columns(q.ast, Escape) mustEqual Some(List("first", "last", "age", "isActive"))
      columns(q.ast, MysqlEscape) mustEqual Some(List("first", "last", "age", "isActive"))
    }
  }

  "fails if fields read the same column" - {
    "for nested case classes of the same type" in {
      val e = intercept[IllegalStateException] {
        columns(quote(sql"SELECT * FROM couple".as[Query[Couple]]).ast, Literal)
      }
      e.getMessage must include("her.first, him.first (`first`); her.last, him.last (`last`)")
    }
    "for names the naming strategy maps to the same column" in {
      val e = intercept[IllegalStateException] {
        columns(quote(sql"SELECT * FROM spelling".as[Query[Spelling]]).ast, SnakeCase)
      }
      e.getMessage must include("firstName, first_name (`first_name`)")
    }
    "only when the context supports decoding by name" in {
      testContext.run(sql"SELECT * FROM couple".as[Query[Couple]]).string mustEqual "SELECT * FROM couple"
    }
  }

  "no columns for" - {
    "raw queries returning tuples" in {
      columns(quote(sql"SELECT a, b FROM t".as[Query[(Int, String)]]).ast, Literal) mustEqual None
    }
    "raw queries returning values" in {
      columns(quote(sql"SELECT a FROM t".as[Query[Int]]).ast, Literal) mustEqual None
    }
    "raw queries nested in a larger query" in {
      columns(quote(sql"SELECT * FROM person".as[Query[Person]].filter(_.age > 1)).ast, Literal) mustEqual None
    }
    "queries Quill generates" in {
      columns(quote(query[Person]).ast, Literal) mustEqual None
    }
  }
}
