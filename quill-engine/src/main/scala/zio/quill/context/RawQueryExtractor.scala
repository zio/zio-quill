package zio.quill.context

import java.util.concurrent.atomic.AtomicReference

object RawQueryExtractor {
  def apply[Row, Session, T](
    names: List[String],
    lookup: (Row, List[String]) => Array[Int],
    decode: Array[Int] => ((Row, Session) => T)
  ): (Row, Session) => T = {
    // Keep the row and its decoder together: an effect or stream may reuse this extractor concurrently.
    val resolved = new AtomicReference[(AnyRef, (Row, Session) => T)]()
    (row, session) => {
      val current = row.asInstanceOf[AnyRef]
      val cached  = resolved.get()
      val extract =
        if (cached != null && (cached._1 eq current)) cached._2
        else {
          val extract = decode(lookup(row, names))
          resolved.set((current, extract))
          extract
        }
      extract(row, session)
    }
  }
}
