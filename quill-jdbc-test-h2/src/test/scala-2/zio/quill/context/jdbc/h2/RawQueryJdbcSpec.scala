package zio.quill.context.jdbc.h2

import zio.quill.Query
import zio.quill.base.Spec

class RawQueryJdbcSpec extends Spec {

  import testContext._

  case class ContactRow(firstName: String, lastName: String, age: Int, addressFk: Int, extraInfo: String)
  case class Reordered(extraInfo: String, age: Int, lastName: String, firstName: String)
  case class FullName(firstName: String, lastName: String)
  case class Nested(age: Int, name: FullName)
  case class FirstNameAndAge(firstName: String, age: Int)

  val contacts = quote(querySchema[ContactRow]("Contact"))

  override def beforeAll(): Unit = {
    testContext.transaction {
      testContext.run(contacts.delete)
      testContext.run(contacts.insertValue(lift(ContactRow("Alex", "Jones", 60, 2, "foo"))))
    }
    ()
  }

  "raw queries decode case classes by column name" - {
    "when the case class orders its fields differently than the table" in {
      testContext.run(sql"SELECT * FROM Contact".as[Query[Reordered]]) mustEqual
        List(Reordered("foo", 60, "Jones", "Alex"))
    }
    "with nested case classes" in {
      testContext.run(sql"SELECT * FROM Contact".as[Query[Nested]]) mustEqual
        List(Nested(60, FullName("Alex", "Jones")))
    }
    "in dynamic queries" in {
      testContext.run(quote(sql"SELECT * FROM Contact".as[Query[Reordered]]).dynamic) mustEqual
        List(Reordered("foo", 60, "Jones", "Alex"))
    }
    "unless the result has a column more than once" in {
      val e = intercept[IllegalStateException] {
        testContext.run(sql"SELECT c.age, c.firstName, c.firstName FROM Contact c".as[Query[FirstNameAndAge]])
      }
      e.getMessage must include("more than one column `firstName`")
    }
    "unless the result lacks a column" in {
      val e = intercept[IllegalStateException] {
        testContext.run(sql"SELECT c.age FROM Contact c".as[Query[FirstNameAndAge]])
      }
      e.getMessage must include("no column `firstName`")
    }
  }

  "raw queries decode tuples by position" in {
    testContext.run(sql"SELECT c.age, c.firstName FROM Contact c".as[Query[(Int, String)]]) mustEqual
      List((60, "Alex"))
  }
}
