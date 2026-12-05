import sbt.*
import sbt.Keys.*

import scala.sys.process.{Process, ProcessLogger}

object Databases {
  val postgresContainer  = taskKey[String]("Starts the Postgres container and returns its instance id")
  val mysqlContainer     = taskKey[String]("Starts the MySQL container and returns its instance id")
  val sqlServerContainer = taskKey[String]("Starts the SQL Server container and returns its instance id")
  val oracleContainer    = taskKey[String]("Starts the Oracle container and returns its instance id")
  val cassandraContainer = taskKey[String]("Starts the Cassandra container and returns its instance id")

  val postgresReady  = taskKey[Unit]("Loads the test schema into the Postgres container")
  val mysqlReady     = taskKey[Unit]("Loads the test schema into the MySQL container")
  val sqlServerReady = taskKey[Unit]("Loads the test schema into the SQL Server container")
  val oracleReady    = taskKey[Unit]("Loads the test schema into the Oracle container")
  val cassandraReady = taskKey[Unit]("Loads the test schema into the Cassandra container")
  val sqliteReady    = taskKey[Unit]("Creates the SQLite test databases")
  val orientDbReady  = taskKey[Unit]("Starts the OrientDB container")

  val sqllineClasspath = taskKey[String]("Downloads sqlline and the Oracle JDBC driver and returns their classpath")

  private def run(log: Logger, script: String): Unit = {
    val exitCode =
      Process(Seq("bash", "-c", s". build/setup_db_scripts.sh && $script")) ! ProcessLogger(log.info(_), log.warn(_))
    if (exitCode != 0) sys.error(s"Database setup failed: $script")
  }

  private def startContainer(log: Logger, service: String): String = {
    run(log, s"docker compose up -d $service")
    Process(
      Seq("bash", "-c", s"docker inspect -f '{{.Id}} {{.State.StartedAt}}' $$(docker compose ps -q $service)")
    ).!!.trim
  }

  private def setupInContainer(service: String, schema: String, schemaFile: String, setup: String): String =
    s"""send_script $service $schema $schemaFile && send_script $service build/setup_db_scripts.sh setup_db_scripts.sh &&
       |docker compose exec -T $service bash -c ". setup_db_scripts.sh && $setup 127.0.0.1 $schemaFile"""".stripMargin

  val Database = Tags.Tag("database")

  private def container(service: String): Def.Initialize[Task[String]] =
    Def.task(startContainer(streams.value.log, service)).tag(Database)

  val buildSettings: Seq[Setting[?]] = Seq(
    Global / concurrentRestrictions ~= (_.map { rule =>
      Tags.customLimit(tags => rule(tags.updated(Tags.All, Tags.getInt(tags, Tags.All) - Tags.getInt(tags, Database))))
    }),
    postgresContainer  := Def.uncached(container("postgres").value),
    mysqlContainer     := Def.uncached(container("mysql").value),
    sqlServerContainer := Def.uncached(container("sqlserver").value),
    oracleContainer    := Def.uncached(container("oracle").value),
    cassandraContainer := Def.uncached(container("cassandra").value),
    postgresReady      := Def.uncached(Def.cachedTask {
      postgresContainer.value
      run(streams.value.log, "setup_postgres 127.0.0.1 15432")
    }.tag(Database).value),
    mysqlReady := Def.uncached(Def.cachedTask {
      mysqlContainer.value
      run(streams.value.log, "setup_mysql 127.0.0.1 13306")
    }.tag(Database).value),
    sqlServerReady := Def.uncached(Def.cachedTask {
      sqlServerContainer.value
      run(streams.value.log, setupInContainer("sqlserver", "$SQL_SERVER_SCRIPT", "sqlserver-schema.sql", "setup_sqlserver"))
    }.tag(Database).value),
    sqllineClasspath := Def.uncached {
      val resolution = (LocalRootProject / dependencyResolution).value
      val directory  = (ThisBuild / baseDirectory).value / "target" / "sqlline"
      val log        = streams.value.log
      Seq(
        "sqlline"          % "sqlline" % "1.12.0",
        "com.oracle.ojdbc" % "ojdbc8"  % "19.3.0.0"
      ).flatMap(module => resolution.retrieve(module, None, directory, log).fold(w => throw w.resolveException, identity))
        .mkString(java.io.File.pathSeparator)
    },
    oracleReady := Def.uncached(Def.cachedTask {
      oracleContainer.value
      run(streams.value.log, s"setup_oracle 127.0.0.1 11521 ${sqllineClasspath.value}")
    }.tag(Database).value),
    cassandraReady := Def.uncached(Def.cachedTask {
      cassandraContainer.value
      run(streams.value.log, setupInContainer("cassandra", "$CASSANDRA_SCRIPT", "cassandra-schema.cql", "setup_cassandra"))
    }.tag(Database).value),
    sqliteReady   := Def.uncached(Def.task(run(streams.value.log, "setup_sqlite")).tag(Database).value),
    orientDbReady := Def.uncached(Def.task(run(streams.value.log, "docker compose up -d orientdb")).tag(Database).value)
  )

  def testsNeed(databases: TaskKey[Unit]*): Seq[Setting[?]] =
    Seq(testOnly, testQuick).map { testTask =>
      Test / testTask / testExecution := Def.uncached(
        (Test / testTask / testExecution).dependsOn(databases.map(ThisBuild / _) *).value
      )
    }
}
