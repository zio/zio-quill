package zio.quill.context.sql.idiom

import zio.quill._
import zio.quill.base.Spec
import zio.quill.idiom.StringToken

class SQLServerDialectSpec extends Spec {

  "emptySetContainsToken" in {
    SQLServerDialect.emptySetContainsToken(StringToken("w/e")) mustBe StringToken("1 <> 1")
  }

  val ctx = new SqlMirrorContext(SQLServerDialect, Literal) with TestEntities
  import ctx._

  "uses + instead of ||" in {
    val q = quote {
      qr1.map(t => t.s + t.s)
    }
    ctx.run(q).string mustEqual
      "SELECT t.s + t.s FROM TestEntity t"
  }

  "top" in {
    val q = quote {
      qr1.take(15).map(t => t.i)
    }
    ctx.run(q).string mustEqual
      "SELECT TOP (15) t.i FROM TestEntity t"
  }

  "literal booleans" - {
    "boolean expressions" - {
      "uses 1 = 1 instead of true" in {
        ctx.run(qr4.filter(t => true)).string mustEqual
          "SELECT t.i FROM TestEntity4 t WHERE 1 = 1"
      }
      "uses 1 = 0 instead of false" in {
        ctx.run(qr4.filter(t => false)).string mustEqual
          "SELECT t.i FROM TestEntity4 t WHERE 1 = 0"
      }
      "uses 1 = 0 and 1 = 1 altogether" in {
        ctx.run(qr4.filter(t => false).filter(t => true)).string mustEqual
          "SELECT t.i FROM TestEntity4 t WHERE 1 = 0 AND 1 = 1"
      }
    }
    "boolean values" - {
      "uses 1 instead of true" in {
        ctx.run(qr4.map(t => (t.i, true))).string mustEqual
          "SELECT t.i AS _1, 1 AS _2 FROM TestEntity4 t"
      }
      "uses 0 instead of false" in {
        ctx.run(qr4.map(t => (t.i, false))).string mustEqual
          "SELECT t.i AS _1, 0 AS _2 FROM TestEntity4 t"
      }
      "uses 0 and 1 altogether" in {
        ctx.run(qr4.map(t => (t.i, true, false))).string mustEqual
          "SELECT t.i AS _1, 1 AS _2, 0 AS _3 FROM TestEntity4 t"
      }
    }
    "boolean values and expressions together" in {
      ctx.run(qr4.filter(t => true).filter(t => false).map(t => (t.i, false, true))).string mustEqual
        "SELECT t.i AS _1, 0 AS _2, 1 AS _3 FROM TestEntity4 t WHERE 1 = 1 AND 1 = 0"
    }
    "isEmpty on an optional boolean" - {
      "as an expression" in {
        ctx.run(qr4.filter(t => lift(Option.empty[Boolean]).isEmpty)).string mustEqual
          "SELECT t.i FROM TestEntity4 t WHERE ? IS NULL"
      }
      "as a value" in {
        ctx.run(qr4.map(t => lift(Option.empty[Boolean]).isEmpty)).string mustEqual
          "SELECT CASE WHEN ? IS NULL THEN 1 ELSE 0 END FROM TestEntity4 t"
      }
    }
    "nonEmpty on an optional boolean" in {
      ctx.run(qr4.filter(t => lift(Option.empty[Boolean]).nonEmpty)).string mustEqual
        "SELECT t.i FROM TestEntity4 t WHERE ? IS NOT NULL"
      ctx.run(qr4.map(t => lift(Option.empty[Boolean]).nonEmpty)).string mustEqual
        "SELECT CASE WHEN ? IS NOT NULL THEN 1 ELSE 0 END FROM TestEntity4 t"
    }
    "isDefined on an optional boolean" in {
      ctx.run(qr4.filter(t => lift(Option.empty[Boolean]).isDefined)).string mustEqual
        "SELECT t.i FROM TestEntity4 t WHERE ? IS NOT NULL"
      ctx.run(qr4.map(t => lift(Option.empty[Boolean]).isDefined)).string mustEqual
        "SELECT CASE WHEN ? IS NOT NULL THEN 1 ELSE 0 END FROM TestEntity4 t"
    }
    "if" - {
      "simple booleans" in {
        val q = quote {
          qr1.map(t => if (true) true else false)
        }
        ctx.run(q).string mustEqual
          "SELECT CASE WHEN 1 = 1 THEN 1 ELSE 0 END FROM TestEntity t"
      }
      "nested conditions" - {
        "inside then" in {
          val q = quote {
            qr1.map(t =>
              if (true) { if (false) true else false }
              else true
            )
          }
          ctx.run(q).string mustEqual
            "SELECT CASE WHEN 1 = 1 THEN CASE WHEN 1 = 0 THEN 1 ELSE 0 END ELSE 1 END FROM TestEntity t"
        }
        "inside else" in {
          val q = quote {
            qr1.map(t => if (true) true else if (false) true else false)
          }
          ctx.run(q).string mustEqual
            "SELECT CASE WHEN 1 = 1 THEN 1 WHEN 1 = 0 THEN 1 ELSE 0 END FROM TestEntity t"
        }
        "inside both" in {
          val q = quote {
            qr1.map(t =>
              if (true) { if (false) true else false }
              else { if (true) false else true }
            )
          }
          ctx.run(q).string mustEqual
            "SELECT CASE WHEN 1 = 1 THEN CASE WHEN 1 = 0 THEN 1 ELSE 0 END WHEN 1 = 1 THEN 0 ELSE 1 END FROM TestEntity t"
        }
      }
    }
  }

  "offset/fetch" - {

    val withOrd = quote {
      qr1.sortBy(t => t.i)(Ord.desc).map(_.s)
    }

    def offset[T](q: Quoted[Query[T]])      = quote(q.drop(1))
    def offsetFetch[T](q: Quoted[Query[T]]) = quote(q.drop(2).take(3))

    "offset" in {
      ctx.run(offset(withOrd)).string mustEqual
        "SELECT t.s FROM TestEntity t ORDER BY t.i DESC OFFSET 1 ROWS"
    }

    "offset with fetch " in {
      ctx.run(offsetFetch(withOrd)).string mustEqual
        "SELECT t.s FROM TestEntity t ORDER BY t.i DESC OFFSET 2 ROWS FETCH FIRST 3 ROWS ONLY"
    }

    "fail without ordering" in {
      intercept[IllegalStateException] {
        ctx.run(offset(qr1))
      }.getMessage mustEqual "SQLServer does not support OFFSET without ORDER BY"

      intercept[IllegalStateException] {
        ctx.run(offsetFetch(qr1))
      }.getMessage mustEqual "SQLServer does not support OFFSET without ORDER BY"
    }
  }

  "No alias for filtered insert" - {
    "filtered insert" in {
      val q = quote {
        qr1.filter(t => t.i == 123).update(_.l -> 456)
      }
      ctx.run(q).string mustEqual
        "UPDATE TestEntity SET l = 456 WHERE i = 123"
    }
    "filtered insert with co-related subquery" in {
      val q = quote {
        qr1.filter(t => qr2.filter(tt => tt.i == t.i).nonEmpty).update(_.l -> 456)
      }
      ctx.run(q).string mustEqual
        "UPDATE TestEntity SET l = 456 WHERE EXISTS (SELECT tt.s, tt.i, tt.l, tt.o FROM TestEntity2 tt WHERE tt.i = i)"
    }
  }

  "Insert with returning via OUTPUT" - {
    "returning" - {
      "with single column table" in {
        val q = quote {
          qr4.insertValue(lift(TestEntity4(0))).returning(_.i)
        }
        ctx.run(q).string mustEqual
          "INSERT INTO TestEntity4 (i) OUTPUT INSERTED.i VALUES (?)"
      }
      "with multi column table" in {
        val q = quote {
          qr1.insertValue(lift(TestEntity("s", 0, 0L, Some(3), true))).returning(r => (r.i, r.l))
        }
        ctx.run(q).string mustEqual
          "INSERT INTO TestEntity (s,i,l,o,b) OUTPUT INSERTED.i, INSERTED.l VALUES (?, ?, ?, ?, ?)"
      }
      "with multiple fields + operations" in {
        val q = quote {
          qr1.insertValue(lift(TestEntity("s", 1, 2L, Some(3), true))).returning(r => (r.i, r.l + 1))
        }
        ctx.run(q).string mustEqual
          "INSERT INTO TestEntity (s,i,l,o,b) OUTPUT INSERTED.i, INSERTED.l + 1 VALUES (?, ?, ?, ?, ?)"
      }
      "with query - should not compile" in {
        """import ctx._; quote { qr1.insert(lift(TestEntity("s", 1, 2L, Some(3), true))).returning(r => query[TestEntity].filter(t => t.i == r.i)) }""" mustNot compile
      }
    }

    "returningGenerated" - {
      "returning generated with single column table" in {
        val q = quote {
          qr4.insertValue(lift(TestEntity4(0))).returningGenerated(_.i)
        }
        ctx.run(q).string mustEqual
          "INSERT INTO TestEntity4 OUTPUT INSERTED.i DEFAULT VALUES"
      }
      "with multi column table" in {
        val q = quote {
          qr1.insertValue(lift(TestEntity("s", 0, 0L, Some(3), true))).returningGenerated(r => (r.i, r.l))
        }
        ctx.run(q).string mustEqual
          "INSERT INTO TestEntity (s,o,b) OUTPUT INSERTED.i, INSERTED.l VALUES (?, ?, ?)"
      }
      "with multiple fields + operations" in {
        val q = quote {
          qr1.insertValue(lift(TestEntity("s", 0, 0L, Some(3), true))).returningGenerated(r => (r.i, r.l + 1))
        }
        ctx.run(q).string mustEqual
          "INSERT INTO TestEntity (s,o,b) OUTPUT INSERTED.i, INSERTED.l + 1 VALUES (?, ?, ?)"
      }
      "with query - should not compile" in {
        """import ctx._; quote { qr1.insert(lift(TestEntity("s", 0, 0L, Some(3)))).returningGenerated(r => query[TestEntity].filter(t => t.i == r.i)) }""" mustNot compile
      }
    }
  }

  case class Document(filename: String)
  "Like operator should generate proper SQL" in {
    val documents = quote(querySchema[Document]("document"))
    ctx.run(documents.filter(d => d.filename like "A%")).string mustEqual
      "SELECT d.filename FROM document d WHERE d.filename like 'A%'"
  }
}
