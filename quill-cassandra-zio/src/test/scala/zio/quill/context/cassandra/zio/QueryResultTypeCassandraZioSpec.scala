package zio.quill.context.cassandra.zio

import com.datastax.oss.driver.api.core.cql.AsyncResultSet
import zio.quill.context.cassandra.QueryResultTypeCassandraSpec

class QueryResultTypeCassandraZioSpec extends ZioCassandraSpec with QueryResultTypeCassandraSpec {

  val context = testZioDB

  import context._

  override def beforeAll = {
    super.beforeAll()
    result(context.run(deleteAll))
    result(context.run(liftQuery(entries).foreach(e => insert(e))))
    ()
  }

  "query" in {
    result(context.run(selectAll)) mustEqual entries
  }

  "stream" in {
    result(context.stream(selectAll)) mustEqual entries
  }

  "run non-batched action" in {
    case class TestEntity(id: Int, s: String, i: Int, l: Long, o: Int)
    val update = quote {
      query[TestEntity].filter(_.id == lift(1)).update(_.i -> lift(1))
    }
    val actionResult: AsyncResultSet = result(context.run(update))
    actionResult.wasApplied mustBe true
  }

  "querySingle" - {
    "size" in {
      result(context.run(entitySize)) mustEqual 3
    }
    "parametrized size" in {
      result(context.run(parametrizedSize(lift(10000)))) mustEqual 0
    }
  }
}
