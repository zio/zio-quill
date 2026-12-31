package zio.quill

class QuatCachePublicProbe extends Spec {
  case class Cell(x: Int)
  case class Entry(cell: Cell)
  val ctx = new SqlMirrorContext(PostgresDialect, Literal)
  import ctx.*

  def plain = ctx.run(query[Entry]).string

  def encoded = {
    given MappedEncoding[Cell, Int] = MappedEncoding(_.x)
    given MappedEncoding[Int, Cell] = MappedEncoding(Cell(_))
    ctx.run(query[Entry]).string
  }

  "a local mapped encoding changes the SQL projection" in {
    assert(plain == "SELECT x.x FROM Entry x")
    assert(encoded == "SELECT x.cell FROM Entry x")
  }
}
