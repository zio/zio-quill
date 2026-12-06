package zio.quill.context

import com.datastax.oss.driver.api.core.cql.{BoundStatement, PreparedStatement}
import zio.quill.context.cassandra.PrepareStatementCache
import zio.quill.context.cassandra.util.FutureConversions._

import java.util.concurrent.CompletionStage
import scala.concurrent.{ExecutionContext, Future}
import scala.util.Failure
import scala.jdk.FutureConverters._

trait SyncCache { this: CassandraSession =>
  lazy val syncCache                       = new PrepareStatementCache[PreparedStatement](preparedStatementCacheSize)
  def prepare(cql: String): BoundStatement =
    syncCache(cql)(stmt => session.prepare(stmt)).bind()
}

trait AsyncFutureCache { this: CassandraSession =>
  lazy val asyncCache = new PrepareStatementCache[CompletionStage[PreparedStatement]](preparedStatementCacheSize)

  def prepareAsync(cql: String)(implicit executionContext: ExecutionContext): Future[BoundStatement] = {
    val output = asyncCache(cql) { stmt =>
      session.prepareAsync(stmt)
    }.asScala

    output.onComplete {
      case Failure(_) => asyncCache.invalidate(cql)
      case _          => ()
    }
    output.map(_.bind())

  }
}
