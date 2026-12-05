import sbt.*
import sbt.Keys.*

import scala.sys.process.{Process, ProcessLogger}

object Databases {
  val postgresContainer  = taskKey[String]("Starts the Postgres container and returns its instance id")
  val mysqlContainer     = taskKey[String]("Starts the MySQL container and returns its instance id")
  val sqlServerContainer = taskKey[String]("Starts the SQL Server container and returns its instance id")
  val oracleContainer    = taskKey[String]("Starts the Oracle container and returns its instance id")
  val cassandraContainer = taskKey[String]("Starts the Cassandra container and returns its instance id")
  val orientDbContainer  = taskKey[String]("Starts the OrientDB container and returns its instance id")

  val postgresReady  = taskKey[Unit]("Loads the test schema into the Postgres container")
  val mysqlReady     = taskKey[Unit]("Loads the test schema into the MySQL container")
  val sqlServerReady = taskKey[Unit]("Loads the test schema into the SQL Server container")
  val oracleReady    = taskKey[Unit]("Loads the test schema into the Oracle container")
  val cassandraReady = taskKey[Unit]("Loads the test schema into the Cassandra container")
  val sqliteReady    = taskKey[Unit]("Creates the SQLite test databases")
  val orientDbReady  = taskKey[Unit]("Starts the OrientDB container")

  val sqllineClasspath = taskKey[String]("Downloads sqlline and the Oracle JDBC driver and returns their classpath")

  private def run(log: Logger, script: String, environment: (String, String)*): Unit = {
    val exitCode = Process(Seq("bash", "-c", s". build/setup_db_scripts.sh && $script"), None, environment *) !
      ProcessLogger(log.info(_), log.warn(_))
    if (exitCode != 0) sys.error(s"Database setup failed: $script")
  }

  private def startContainer(log: Logger, service: String, schema: String): String = {
    run(log, s"docker compose up -d $service", "QUILL_SCHEMA" -> schema)
    Process(
      Seq("bash", "-c", s"docker inspect -f '{{.Id}} {{.State.StartedAt}}' $$(docker compose ps -q $service)")
    ).!!.trim
  }

  private def setupInContainer(service: String, schema: String, schemaFile: String, setup: String): String =
    s"""send_script $service $schema $schemaFile && send_script $service build/setup_db_scripts.sh setup_db_scripts.sh &&
       |docker compose exec -T $service bash -c ". setup_db_scripts.sh && $setup 127.0.0.1 $schemaFile"""".stripMargin

  val Database = Tags.Tag("database")

  private val testEnvironment = Map(
    "POSTGRES_HOST"             -> "127.0.0.1",
    "POSTGRES_PORT"             -> "15432",
    "POSTGRES_PASSWORD"         -> "postgres",
    "MYSQL_HOST"                -> "127.0.0.1",
    "MYSQL_PORT"                -> "13306",
    "MYSQL_PASSWORD"            -> "root",
    "SQL_SERVER_HOST"           -> "127.0.0.1",
    "SQL_SERVER_PORT"           -> "11433",
    "ORACLE_HOST"               -> "127.0.0.1",
    "ORACLE_PORT"               -> "11521",
    "CASSANDRA_HOST"            -> "127.0.0.1",
    "CASSANDRA_PORT"            -> "19042",
    "CASSANDRA_CONTACT_POINT_0" -> "127.0.0.1:19042",
    "CASSANDRA_DC"              -> "datacenter1",
    "ORIENTDB_HOST"             -> "127.0.0.1",
    "ORIENTDB_PORT"             -> "12424"
  )

  private val databases = Seq(postgresReady, mysqlReady, sqlServerReady, oracleReady, cassandraReady, sqliteReady, orientDbReady)

  private def testTag(database: TaskKey[Unit]): Tags.Tag = Tags.Tag(database.key.label)

  private def container(key: TaskKey[String], service: String, schemaFiles: String*): Setting[?] =
    key := Def.uncached(Def.task {
      val base   = (ThisBuild / baseDirectory).value
      val schema = (("build/setup_db_scripts.sh" +: schemaFiles).map(file => Hash.toHex(Hash(base / file)))).mkString
      startContainer(streams.value.log, service, schema)
    }.tag(Database).value)

  private def ready(key: TaskKey[Unit], container: TaskKey[String], script: Def.Initialize[Task[String]]): Setting[?] =
    key := Def.uncached(Def.cachedTask {
      container.value
      run(streams.value.log, script.value)
    }.tag(Database).value)

  val buildSettings: Seq[Setting[?]] = Seq(
    Global / concurrentRestrictions ~= (_.map { rule =>
      Tags.customLimit(tags => rule(tags.updated(Tags.All, Tags.getInt(tags, Tags.All) - Tags.getInt(tags, Database))))
    }),
    Global / concurrentRestrictions ++= databases.map(database => Tags.limit(testTag(database), 1)),
    container(
      postgresContainer,
      "postgres",
      "quill-sql-test/src/test/sql/postgres-schema.sql",
      "quill-sql-test/src/test/sql/postgres-doobie-schema.sql"
    ),
    container(mysqlContainer, "mysql", "quill-sql-test/src/test/sql/mysql-schema.sql"),
    container(sqlServerContainer, "sqlserver", "quill-sql-test/src/test/sql/sqlserver-schema.sql"),
    container(oracleContainer, "oracle", "quill-sql-test/src/test/sql/oracle-schema.sql"),
    container(cassandraContainer, "cassandra", "quill-cassandra/src/test/cql/cassandra-schema.cql"),
    container(orientDbContainer, "orientdb"),
    ready(postgresReady, postgresContainer, Def.task("setup_postgres 127.0.0.1 15432")),
    ready(mysqlReady, mysqlContainer, Def.task("setup_mysql 127.0.0.1 13306")),
    ready(
      sqlServerReady,
      sqlServerContainer,
      Def.task(setupInContainer("sqlserver", "$SQL_SERVER_SCRIPT", "sqlserver-schema.sql", "setup_sqlserver"))
    ),
    ready(oracleReady, oracleContainer, Def.task(s"setup_oracle 127.0.0.1 11521 ${sqllineClasspath.value}")),
    ready(
      cassandraReady,
      cassandraContainer,
      Def.task(setupInContainer("cassandra", "$CASSANDRA_SCRIPT", "cassandra-schema.cql", "setup_cassandra"))
    ),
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
    sqliteReady   := Def.uncached(Def.task(run(streams.value.log, "setup_sqlite")).tag(Database).value),
    orientDbReady := Def.uncached { orientDbContainer.value; () }
  )

  def testsNeed(databases: TaskKey[Unit]*): Seq[Setting[?]] =
    (Test / envVars := Def.uncached((Test / envVars).value ++ testEnvironment)) +: Seq(test, testSelected, testQuick).flatMap { testTask =>
      Seq(
        Test / testTask / testExecution := Def.uncached(
          (Test / testTask / testExecution).dependsOn(databases.map(ThisBuild / _) *).value
        ),
        Test / testTask / tags ++= databases.map(database => testTag(database) -> 1)
      )
    }
}
