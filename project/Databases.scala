import sbt.*
import sbt.Keys.*

import sjsonnew.BasicJsonProtocol.*

import scala.sys.process.{Process, ProcessLogger}

object Databases {
  val postgresReady  = taskKey[Map[String, String]]("Loads the test schema into the Postgres container and returns the environment its tests need")
  val mysqlReady     = taskKey[Map[String, String]]("Loads the test schema into the MySQL container and returns the environment its tests need")
  val sqlServerReady = taskKey[Map[String, String]]("Loads the test schema into the SQL Server container and returns the environment its tests need")
  val oracleReady    = taskKey[Map[String, String]]("Loads the test schema into the Oracle container and returns the environment its tests need")
  val cassandraReady = taskKey[Map[String, String]]("Loads the test schema into the Cassandra container and returns the environment its tests need")
  val sqliteReady    = taskKey[Map[String, String]]("Creates the SQLite test databases and returns the environment its tests need")
  val orientDbReady  = taskKey[Map[String, String]]("Starts the OrientDB container and returns the environment its tests need")

  val sqllineClasspath = taskKey[String]("Downloads sqlline and the Oracle JDBC driver and returns their classpath")

  private def run(log: Logger, command: Seq[String]): Unit = {
    val exitCode = Process(command) ! ProcessLogger(log.info(_), log.warn(_))
    if (exitCode != 0) sys.error(s"Database setup failed: ${command.mkString(" ")}")
  }

  private def instance(service: String): String = {
    val id = Process(Seq("docker", "compose", "ps", "-q", service)).!!.trim
    Process(Seq("docker", "inspect", "-f", "{{.Id}} {{.State.StartedAt}}", id)).!!.trim
  }

  private def setupInContainer(service: String, files: String*): Seq[Seq[String]] = {
    val names = files.map(file => new File(file).getName)
    files.zip(names).map { case (file, name) => Seq("docker", "compose", "cp", file, s"$service:/$name") } :+
      (Seq("docker", "compose", "exec", "-T", service, "bash") ++ names)
  }

  private def hashes(files: Seq[String]): Def.Initialize[Task[Seq[String]]] = Def.task {
    val base = (ThisBuild / baseDirectory).value
    files.map(file => Hash.toHex(Hash(base / file)))
  }

  val Database = Tags.Tag("database")

  private val host          = "127.0.0.1"
  private val postgresPort  = 15432
  private val mysqlPort     = 13306
  private val sqlServerPort = 11433
  private val oraclePort    = 11521
  private val cassandraPort = 19042
  private val orientDbPort  = 12424

  private val postgresSchema       = "quill-sql-test/src/test/sql/postgres-schema.sql"
  private val postgresDoobieSchema = "quill-sql-test/src/test/sql/postgres-doobie-schema.sql"
  private val mysqlSchema          = "quill-sql-test/src/test/sql/mysql-schema.sql"
  private val sqlServerSchema      = "quill-sql-test/src/test/sql/sqlserver-schema.sql"
  private val oracleSchema         = "quill-sql-test/src/test/sql/oracle-schema.sql"
  private val cassandraSchema      = "quill-cassandra/src/test/cql/cassandra-schema.cql"
  private val sqliteSchema         = "quill-jdbc/src/test/resources/sql/sqlite-schema.sql"

  private val databases = Seq(postgresReady, mysqlReady, sqlServerReady, oracleReady, cassandraReady, sqliteReady, orientDbReady)

  private def testTag(database: TaskKey[Map[String, String]]): Tags.Tag = Tags.Tag(database.key.label)

  private def start(service: String): Def.Initialize[Task[Unit]] =
    Def.task(run(streams.value.log, Seq("docker", "compose", "up", "-d", "--wait", service))).tag(Database)

  private def ready(
    service: String,
    setup: Def.Initialize[Task[Seq[Seq[String]]]],
    files: Seq[String],
    environment: (String, String)*
  ): Def.Initialize[Task[Map[String, String]]] =
    Def.task {
      start(service).value
      val log      = streams.value.log
      val commands = setup.value
      val store    = streams.value.cacheStoreFactory.make("loaded")
      Tracked.inputChanged[(String, Seq[String]), Unit](store) { (changed, _) =>
        if (changed) {
          store.delete()
          commands.foreach(run(log, _))
        }
      }((instance(service), hashes(files).value))
      environment.toMap
    }.tag(Database)

  val buildSettings: Seq[Setting[?]] = Seq(
    Global / concurrentRestrictions ~= (_.map { rule =>
      Tags.customLimit(tags => rule(tags.updated(Tags.All, Tags.getInt(tags, Tags.All) - Tags.getInt(tags, Database))))
    }),
    Global / concurrentRestrictions ++= databases.map(database => Tags.limit(testTag(database), 1)),
    postgresReady := Def.uncached(
      ready(
        "postgres",
        Def.task(
          Seq(Seq("bash", "build/setup_postgres.sh", host, postgresPort.toString, postgresSchema, postgresDoobieSchema))
        ),
        Seq("build/setup_postgres.sh", postgresSchema, postgresDoobieSchema),
        "POSTGRES_HOST"     -> host,
        "POSTGRES_PORT"     -> postgresPort.toString,
        "POSTGRES_PASSWORD" -> "postgres"
      ).value
    ),
    mysqlReady := Def.uncached(
      ready(
        "mysql",
        Def.task(Seq(Seq("bash", "build/setup_mysql.sh", host, mysqlPort.toString, mysqlSchema))),
        Seq("build/setup_mysql.sh", mysqlSchema),
        "MYSQL_HOST"     -> host,
        "MYSQL_PORT"     -> mysqlPort.toString,
        "MYSQL_PASSWORD" -> "root"
      ).value
    ),
    sqlServerReady := Def.uncached(
      ready(
        "sqlserver",
        Def.task(setupInContainer("sqlserver", "build/setup_sqlserver.sh", sqlServerSchema)),
        Seq("build/setup_sqlserver.sh", sqlServerSchema),
        "SQL_SERVER_HOST" -> host,
        "SQL_SERVER_PORT" -> sqlServerPort.toString
      ).value
    ),
    oracleReady := Def.uncached(
      ready(
        "oracle",
        Def.task(
          Seq(Seq("bash", "build/setup_oracle.sh", host, oraclePort.toString, sqllineClasspath.value, oracleSchema))
        ),
        Seq("build/setup_oracle.sh", oracleSchema),
        "ORACLE_HOST" -> host,
        "ORACLE_PORT" -> oraclePort.toString
      ).value
    ),
    cassandraReady := Def.uncached(
      ready(
        "cassandra",
        Def.task(setupInContainer("cassandra", "build/setup_cassandra.sh", cassandraSchema)),
        Seq("build/setup_cassandra.sh", cassandraSchema),
        "CASSANDRA_HOST"            -> host,
        "CASSANDRA_PORT"            -> cassandraPort.toString,
        "CASSANDRA_CONTACT_POINT_0" -> s"$host:$cassandraPort",
        "CASSANDRA_DC"              -> "datacenter1"
      ).value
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
    sqliteReady := Def.uncached {
      Def.task {
        val database = ((ThisBuild / baseDirectory).value / "target" / "quill_test.db").getPath
        run(streams.value.log, Seq("bash", "build/setup_sqlite.sh", database, sqliteSchema))
        Map("SQLITE_DATABASE" -> database)
      }.tag(Database).value
    },
    orientDbReady := Def.uncached {
      start("orientdb").value
      Map("ORIENTDB_HOST" -> host, "ORIENTDB_PORT" -> orientDbPort.toString)
    }
  )

  def testsNeed(databases: TaskKey[Map[String, String]]*): Seq[Setting[?]] =
    (Test / envVars := Def.uncached((Test / envVars).value ++ databases.map(ThisBuild / _).join.value.flatten)) +:
      Seq(test, testSelected, testQuick).map { testTask =>
        Test / testTask / tags ++= databases.map(database => testTag(database) -> 1)
      }
}
