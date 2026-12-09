import sbt.*
import sbt.Keys.*

object ScalaRows {
  val scala213Version = "2.13.18"
  val scala3Version   = "3.9.0"

  // Settings of the Scala 3 sources that came from zio-protoquill
  val protoquillSettings: Seq[Setting[?]] = Seq(
    scalacOptions ++= Seq(
      "-language:implicitConversions",
      "-no-indent",
      "-source:3.3" // Suppress `implicit` keyword deprecation warnings for gradual migration
    )
  )

  extension(matrix: ProjectMatrix) {
    def scala2Row(configure: Project => Project = identity): ProjectMatrix =
      matrix.jvmPlatform(Seq(scala213Version), Nil, configure)

    // The Scala 3 sources of the modules that also exist for Scala 2 come from zio-protoquill
    def scala3Row(configure: Project => Project = identity): ProjectMatrix =
      matrix.jvmPlatform(Seq(scala3Version), Nil, project => configure(project.settings(protoquillSettings *)))
  }
}
