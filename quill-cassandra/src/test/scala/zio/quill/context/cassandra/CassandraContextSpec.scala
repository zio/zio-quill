package zio.quill.context.cassandra

import com.datastax.oss.driver.api.core.cql.AsyncResultSet
import com.datastax.oss.driver.api.core.cql.ResultSet
import zio.quill._
import zio.quill.base.Spec
import zio.quill.context.ExecutionInfo

import scala.concurrent.ExecutionContext.Implicits.{global => ec}
import scala.util.{Success, Try}

class CassandraContextSpec extends Spec {

  "run non-batched action" - {

    "async" in {
      import testAsyncDB._
      case class TestEntity(id: Int, s: String, i: Int, l: Long, o: Int)
      val update: Quoted[Update[TestEntity]] = quote {
        query[TestEntity].filter(_.id == lift(1)).update(_.i -> lift(1))
      }
      val result: AsyncResultSet = await(testAsyncDB.run(update))
      result.wasApplied mustBe true
    }
    "sync" in {
      import testSyncDB._
      case class TestEntity(id: Int, s: String, i: Int, l: Long, o: Int)
      val update = quote {
        query[TestEntity].filter(_.id == lift(1)).update(_.i -> lift(1))
      }
      val result: ResultSet = testSyncDB.run(update)
      result.wasApplied mustBe true
    }
  }

  "fail on returning" in {
    import testSyncDB._
    val p: Prepare        = (x, session) => (Nil, x)
    val e: Extractor[Int] = (_, _) => 1

    intercept[IllegalStateException](executeActionReturning("", p, e, "")(ExecutionInfo.unknown, ())).getMessage mustBe
      intercept[IllegalStateException](executeBatchActionReturning(Nil, e)(ExecutionInfo.unknown, ())).getMessage
  }

  "probe" in {
    testSyncDB.probe("SELECT * FROM TestEntity") mustBe Success(())
  }

  "return failed future on `prepare` error in async context" - {
    "query" - {
      val f = testAsyncDB.executeQuery("bad cql")(ExecutionInfo.unknown, ())
      Try(await(f)).isFailure mustEqual true
      ()
    }
    "action" - {
      val f = testAsyncDB.executeAction("bad cql")(ExecutionInfo.unknown, ())
      Try(await(f)).isFailure mustEqual true
      ()
    }
  }
}
