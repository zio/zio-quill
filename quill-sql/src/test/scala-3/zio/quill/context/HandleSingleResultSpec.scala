package zio.quill.context

import ch.qos.logback.classic.{Logger => LogbackLogger}
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory
import zio.quill._

class HandleSingleResultSpec extends Spec {
  class SingleResultContext extends MirrorContext(MirrorIdiom, Literal) {
    def single(list: List[Int]): Int = handleSingleResult("SELECT 1", list)
  }
  val ctx = new SingleResultContext

  "logs an error and returns the first row when there is more than one" in {
    val logger = LoggerFactory.getLogger(classOf[Context[?, ?]]).asInstanceOf[LogbackLogger]
    val appender = new ListAppender[ILoggingEvent]
    appender.start()
    logger.addAppender(appender)
    try {
      ctx.single(List(1, 2)) mustEqual 1
      appender.list.size mustEqual 1
      appender.list.get(0).getFormattedMessage must include("Expected a single result from the query: `SELECT 1`")
    } finally logger.detachAppender(appender)
  }
}
