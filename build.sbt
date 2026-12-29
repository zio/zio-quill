import java.io.{File => JFile}
import ScalaRows.*
import com.jsuereth.sbtpgp.PgpKeys.publishSigned

import zio.sbt.ZioSbtCiPlugin.{releaseJobs, CacheDependencies, Checkout, SetupJava, SetupSBT}
import zio.sbt.githubactions.{Condition, Job, Step, Strategy}

Global / onChangedBuildSource := ReloadOnSourceChanges
Global / commands ++= CompileBenchmarks.commands(`quill-benchmarks`.jvm(scala3Version))

inThisBuild(Databases.buildSettings)

inThisBuild(
  List(
    organization := "dev.zio",
    homepage     := Some(uri("https://zio.dev/zio-quill")),
    licenses     := List(("Apache License 2.0", uri("http://www.apache.org/licenses/LICENSE-2.0"))),
    developers   := List(
      Developer("fwbrasil", "Flavio W. Brasil", "", uri("https://github.com/fwbrasil")),
      Developer("deusaquilus", "Alexander Ioffe", "", uri("https://github.com/deusaquilus"))
    ),
    scmInfo := Some(
      ScmInfo(uri("https://github.com/zio/zio-quill"), "git:git@github.com:zio/zio-quill.git")
    ),
    publishTo := {
      val centralSnapshots = "https://central.sonatype.com/repository/maven-snapshots/"
      if (isSnapshot.value) Some("central-snapshots" at centralSnapshots)
      else localStaging.value
    },
    scalafmtOnCompile := !insideCI.value
  ) ++ ciSettings
)

lazy val ciSettings: Seq[Setting[?]] = Seq(
  ciEnabledBranches := Seq("master"),
  // See:
  //  - https://stackoverflow.com/a/73708006
  //  - https://stackoverflow.com/questions/73465937/apache-spark-3-3-0-breaks-on-java-17-with-cannot-access-class-sun-nio-ch-direct
  ciWorkflowEnv := Map(
    "JDK_JAVA_OPTIONS" -> "-Xms6G -Xmx6G -XX:+UseG1GC --add-exports java.base/sun.nio.ch=ALL-UNNAMED"
  ),
  ciLintJobs := Def.setting {
    Seq(
      Job(
        id = "lint",
        name = "Lint",
        steps = Seq(Checkout.value, SetupJava("17"), SetupSBT, CacheDependencies) ++
          ciCheckGithubWorkflowSteps.value ++
          Seq(Step.SingleStep(name = "Check scalafmt", run = Some("sbt --no-colors scalafmtCheckAll")))
      )
    )
  }.value,
  // Tests run as part of the build jobs, so there are no separate test jobs
  ciTestJobs := Seq.empty,
  // The pull-request-only `docs` job must not be part of the `ci` aggregate: it is skipped on pushes and releases, and
  // a skipped job anywhere in the chain makes the `release` job (which needs `ci`) skip as well.
  ciPullRequestApprovalJobs := Seq("lint", "build"),
  ciBuildJobs               := Def.setting {
    Seq(
      Job(
        id = "build",
        name = "Build ${{ matrix.build }}",
        strategy = Some(
          Strategy(
            matrix = Map("build" -> List("scala3", "db", "sqltest", "codegen")),
            failFast = false
          )
        ),
        steps = Seq(
          Checkout.value,
          SetupJava("17"),
          SetupSBT,
          CacheDependencies,
          Step.SingleStep(
            name = "Build modules",
            run = Some("sbt --no-colors ${{ matrix.build }}/test"),
            env = Map(
              "JAVA_OPTS" -> "-Dquill.macro.log=false -Xms4g -Xmx4g -Xss10m -XX:ReservedCodeCacheSize=256m -XX:+TieredCompilation"
            )
          )
        )
      ),
      // Replaces the former `site.yml` pull request check: the README must be up to date and the website must build.
      // `rm -rf website` is needed because `docs/checkReadme` runs mdoc, which creates `website/docs`, and
      // `installWebsite` skips scaffolding when the website directory already exists.
      Job(
        id = "docs",
        name = "Docs",
        condition = Some(Condition.Expression("github.event_name == 'pull_request'")),
        steps = Seq(
          Checkout.value,
          SetupJava("17"),
          SetupSBT,
          CacheDependencies,
          Step.SingleStep(name = "Check if the README file is up to date", run = Some("sbt --no-colors docs/checkReadme")),
          Step.SingleStep(
            name = "Check website build process",
            run = Some("rm -rf website; sbt --no-colors docs/clean; sbt --no-colors docs/buildWebsite")
          )
        )
      )
    )
  }.value,
  // By default sbt-ci-release uses `+publishSigned` / `+publish`; the project matrix already covers every Scala
  // version, so a single run without `+` publishes everything.
  ciReleaseJobs := Def.setting {
    releaseJobs.value.map { job =>
      job.withSteps(
        (job.steps.init :+ Step.SingleStep(
          name = "Release",
          run = Some("sbt --no-colors -Dquill.macro.log=false ci-release"),
          env = Map(
            "CI_RELEASE"          -> "publishSigned",
            "CI_SNAPSHOT_RELEASE" -> "publish",
            "PGP_PASSPHRASE"      -> "${{ secrets.PGP_PASSPHRASE }}",
            "PGP_SECRET"          -> "${{ secrets.PGP_SECRET }}",
            "SONATYPE_PASSWORD"   -> "${{ secrets.SONATYPE_PASSWORD }}",
            "SONATYPE_USERNAME"   -> "${{ secrets.SONATYPE_USERNAME }}"
          )
        )) *
      )
    }
  }.value
)

val CodegenTag = Tags.Tag("CodegenTag")
(Global / concurrentRestrictions) += Tags.exclusive(CodegenTag)

// The CI jobs are cut along what they have to compile: every job compiles all the modules its tests depend on, so
// modules that share expensive dependencies (the Scala 3 `quill-sql`, the Scala 2 `quill-sql-test`) go into one job.

// Scala 2.13 modules whose tests don't need the `quill-sql-test` test classes
lazy val dbModules = Seq(
  `quill-engine`,
  `quill-core`,
  `quill-sql`,
  `quill-zio`,
  `quill-util`,
  `quill-jdbc`,
  `quill-jdbc-test-h2`,
  `quill-jdbc-test-mysql`,
  `quill-jdbc-test-oracle`,
  `quill-jdbc-test-postgres`,
  `quill-jdbc-test-sqlite`,
  `quill-jdbc-test-sqlserver`,
  `quill-jdbc-zio`
)

// Scala 2.13 modules around `quill-sql-test`, plus the big data modules
lazy val sqltestModules = Seq(
  `quill-sql-test`,
  `quill-doobie`,
  `quill-spark`,
  `quill-cassandra`,
  `quill-cassandra-zio`,
  `quill-cassandra-pekko`,
  `quill-orientdb`
)

lazy val codegenModules = Seq(`quill-codegen`, `quill-codegen-jdbc`)

lazy val aggregateSettings = Seq(
  publishArtifact      := false,
  publish / skip       := true,
  publishLocal / skip  := true,
  publishSigned / skip := true
)

def aggregateProject(id: String, modules: Seq[ProjectReference]): Project =
  Project(id, file("aggregates") / id)
    .settings(aggregateSettings *)
    .aggregate(modules *)

def scala213(modules: Seq[ProjectMatrix]): Seq[ProjectReference] = modules.map(_.jvm(scala213Version))

lazy val scala3Modules = Seq(
  `quill-benchmarks`,
  `quill-engine`,
  `quill-util`,
  `quill-sql`,
  `quill-sql-test`,
  `quill-jdbc`,
  `quill-jdbc-test-h2`,
  `quill-jdbc-test-mysql`,
  `quill-jdbc-test-oracle`,
  `quill-jdbc-test-postgres`,
  `quill-jdbc-test-sqlite`,
  `quill-jdbc-test-sqlserver`,
  `quill-doobie`,
  `quill-zio`,
  `quill-jdbc-zio`,
  `quill-caliban`,
  `quill-cassandra`,
  `quill-cassandra-zio`
)

def scala3Rows(modules: Seq[ProjectMatrix]): Seq[ProjectReference] = modules.map(_.jvm(scala3Version))

lazy val scala3  = aggregateProject("scala3", scala3Rows(scala3Modules))
lazy val db      = aggregateProject("db", scala213(dbModules))
lazy val sqltest = aggregateProject("sqltest", scala213(sqltestModules))
lazy val codegen = aggregateProject("codegen", scala213(codegenModules))

lazy val `quill` =
  (project in file("."))
    .settings(aggregateSettings *)
    .aggregate(scala3, db, sqltest, codegen)

lazy val `quill-util` =
  projectMatrix
    .jvmPlatform(scalaVersions = Seq(scala213Version, scala3Version))
    .settings(commonSettings *)
    .settings(
      Test / fork                            := true,
      libraryDependencies += "org.scalameta" %% "scalafmt-core" % "3.11.5"
    )
    .enablePlugins(MimaPlugin)

lazy val `quill-engine` =
  projectMatrix
    .jvmPlatform(scalaVersions = Seq(scala213Version, scala3Version))
    .settings(commonSettings *)
    .settings(
      libraryDependencies ++= Seq(
        "com.typesafe"                  % "config"        % "1.4.10",
        "com.typesafe.scala-logging"   %% "scala-logging" % "4.0.0",
        ("com.github.takayahilton"     %% "sql-formatter" % "1.2.1").cross(CrossVersion.for3Use2_13),
        "io.suzaku"                    %% "boopickle"     % "1.5.0",
        "com.lihaoyi"                  %% "pprint"        % "0.9.6",
        "com.github.ben-manes.caffeine" % "caffeine"      % "3.3.1"
      ),
      coverageExcludedPackages := "<empty>;.*AstPrinter;.*Using;zio.quill.Model;zio.quill.ScalarTag;zio.quill.QuotationTag"
    )
    .enablePlugins(MimaPlugin)

lazy val `quill-core` =
  projectMatrix
    .jvmPlatform(scalaVersions = Seq(scala213Version))
    .settings(commonSettings *)
    .settings(
      libraryDependencies ++= Seq(
        "com.typesafe"                % "config"        % "1.4.10",
        "dev.zio"                    %% "zio-logging"   % "2.5.5",
        "dev.zio"                    %% "zio"           % Version.zio,
        "dev.zio"                    %% "zio-streams"   % Version.zio,
        "com.typesafe.scala-logging" %% "scala-logging" % "4.0.0"
      ),
      Test / fork := true
    )
    .dependsOn(`quill-engine` % "compile->compile")
    .enablePlugins(MimaPlugin)

lazy val `quill-sql` =
  projectMatrix
    .scala2Row(_.dependsOn(`quill-core`.jvm(scala213Version) % "compile->compile"))
    .scala3Row(
      _.settings(
        libraryDependencies ++= Seq(
          "io.suzaku"                  %% "boopickle"              % "1.5.0",
          "com.lihaoyi"                %% "pprint"                 % "0.9.6",
          "dev.zio"                    %% "zio"                    % Version.zio,
          "com.typesafe.scala-logging" %% "scala-logging"          % "4.0.0",
          "org.scalatest"              %% "scalatest-mustmatchers" % "3.2.20" % Test,
          "com.vladsch.flexmark"        % "flexmark-all"           % "0.64.8" % Test
        )
      ).dependsOn(`quill-util`.jvm(scala3Version) % "compile->compile")
    )
    .settings(commonSettings *)
    .dependsOn(`quill-engine` % "compile->compile")
    .enablePlugins(MimaPlugin)

lazy val `quill-sql-test` =
  projectMatrix
    .scala2Row(
      _.dependsOn(
        `quill-core`.jvm(scala213Version)     % "test->test",
        `quill-test-kit`.jvm(scala213Version) % "test->test"
      )
    )
    .scala3Row(_.settings(Test / testOptions += Tests.Argument("-oF")))
    .settings(commonSettings *)
    .settings(noPublishSettings *)
    .dependsOn(`quill-sql` % "compile->compile;test->test")
    .enablePlugins(MimaPlugin)

lazy val `quill-codegen` =
  projectMatrix
    .jvmPlatform(scalaVersions = Seq(scala213Version))
    .settings(commonSettings *)
    .dependsOn(`quill-core` % "compile->compile;test->test")

lazy val `quill-codegen-jdbc` =
  projectMatrix
    .jvmPlatform(scalaVersions = Seq(scala213Version))
    .settings(Databases.testsNeed(Databases.postgresReady, Databases.mysqlReady, Databases.sqlServerReady, Databases.oracleReady, Databases.sqliteReady) *)
    .settings(commonSettings *)
    .settings(jdbcTestingLibraries *)
    .settings(
      Test / fork := true,
      libraryDependencies ++= Seq(
        "org.scala-lang" % "scala-compiler" % scalaVersion.value % Test
      )
    )
    .dependsOn(`quill-codegen` % "compile->compile;test->test")
    .dependsOn(`quill-jdbc` % "compile->compile")

//lazy val `quill-codegen-tests` =
//  (project in file("quill-codegen-tests"))
//    .settings(commonSettings*)
//    .settings(
//      publish / skip                         := true,
//      libraryDependencies += "org.scala-lang" % "scala-compiler" % scalaVersion.value % Test,
//      Test / fork                            := true,
//      (Test / sourceGenerators) += Def.task {
//        def recursiveList(file: JFile): List[JFile] =
//          if (file.isDirectory)
//            Option(file.listFiles()).map(_.flatMap(child => recursiveList(child)).toList).toList.flatten
//          else
//            List(file)
//        val r          = (Compile / runner).value
//        val s          = streams.value.log
//        val sourcePath = sourceManaged.value
//        val classPath  = (`quill-codegen-jdbc` / Test / fullClasspath).value.map(_.data)
//
//        // We could put the code generated products directly in the `sourcePath` directory but for some reason
//        // intellij doesn't like it unless there's a `main` directory inside.
//        val fileDir = new File(sourcePath, "main").getAbsoluteFile
//        val dbs     = Seq("testH2DB", "testMysqlDB", "testPostgresDB", "testSqliteDB", "testSqlServerDB", "testOracleDB")
//        println(s"Running code generation for DBs: ${dbs.mkString(", ")}")
//        r.run(
//          "zio.quill.codegen.integration.CodegenTestCaseRunner",
//          classPath,
//          fileDir.getAbsolutePath +: dbs,
//          s
//        )
//        recursiveList(fileDir)
//      }.tag(CodegenTag)
//    )
//    .dependsOn(`quill-codegen-jdbc` % "compile->test")

val excludeTests =
  sys.props.getOrElse("excludeTests", "false") match {
    case "false" => ExcludeTests.Include
    case "true"  => ExcludeTests.Exclude
    case regex   => ExcludeTests.KeepSome(regex)
  }

val debugMacro =
  sys.props.getOrElse("debugMacro", "false").toBoolean

lazy val `quill-jdbc` =
  projectMatrix
    .scala2Row(
      _.dependsOn(
        `quill-core`.jvm(scala213Version)     % "test->test",
        `quill-test-kit`.jvm(scala213Version) % "test->test"
      )
    )
    .scala3Row(_.dependsOn(`quill-sql`.jvm(scala3Version) % "test->test"))
    .settings(commonSettings *)
    .settings(jdbcTestingSettings *)
    .dependsOn(`quill-sql` % "compile->compile")
    .enablePlugins(MimaPlugin)

lazy val `quill-benchmarks` =
  projectMatrix
    .scala3Row()
    .enablePlugins(JmhPlugin)
    .settings(aggregateSettings *)
    .settings(
      scalacOptions += "-release:17",
      Test / scalacOptions += "-Werror",
      // Compile the fixtures in CI and give JMH the same sources to compile at run time.
      Compile / resourceDirectory := (Test / sourceDirectory).value / "scala-3",
      // Keep precompiled fixtures off the benchmark classpath, including sbt 2's packaged test JAR.
      Jmh / fullClasspath := {
        val fixtures = (Test / exportedProducts).value.map(_.data.id).toSet
        (Jmh / fullClasspath).value.filterNot(entry => fixtures(entry.data.id))
      },
      Jmh / fullClasspathAsJars := {
        val fixtures = (Test / exportedProductJars).value.map(_.data.id).toSet
        (Jmh / fullClasspathAsJars).value.filterNot(entry => fixtures(entry.data.id))
      },
      libraryDependencies += "org.scala-lang" %% "scala3-compiler" % scalaVersion.value
    )
    .dependsOn(`quill-jdbc` % "compile->compile")

lazy val `quill-jdbc-test-h2` =
  projectMatrix
    .scala2Row(_.dependsOn(`quill-test-kit`.jvm(scala213Version) % "test->test"))
    .scala3Row()
    .settings(commonSettings *)
    .settings(jdbcTestingSettings *)
    .settings(noPublishSettings *)
    .dependsOn(`quill-jdbc` % "compile->compile;test->test")
    .enablePlugins(MimaPlugin)

lazy val `quill-jdbc-test-mysql` =
  projectMatrix
    .scala2Row(_.dependsOn(`quill-test-kit`.jvm(scala213Version) % "test->test"))
    .scala3Row()
    .settings(Databases.testsNeed(Databases.mysqlReady) *)
    .settings(commonSettings *)
    .settings(jdbcTestingSettings *)
    .settings(noPublishSettings *)
    .dependsOn(`quill-jdbc` % "compile->compile;test->test")
    .enablePlugins(MimaPlugin)

lazy val `quill-jdbc-test-oracle` =
  projectMatrix
    .scala2Row(_.dependsOn(`quill-test-kit`.jvm(scala213Version) % "test->test"))
    .scala3Row()
    .settings(Databases.testsNeed(Databases.oracleReady) *)
    .settings(commonSettings *)
    .settings(jdbcTestingSettings *)
    .settings(noPublishSettings *)
    .dependsOn(`quill-jdbc` % "compile->compile;test->test")
    .enablePlugins(MimaPlugin)

lazy val `quill-jdbc-test-postgres` =
  projectMatrix
    .scala2Row(_.dependsOn(`quill-test-kit`.jvm(scala213Version) % "test->test"))
    .scala3Row()
    .settings(Databases.testsNeed(Databases.postgresReady) *)
    .settings(commonSettings *)
    .settings(jdbcTestingSettings *)
    .settings(noPublishSettings *)
    .dependsOn(`quill-jdbc` % "compile->compile;test->test")
    .enablePlugins(MimaPlugin)

lazy val `quill-jdbc-test-sqlite` =
  projectMatrix
    .scala2Row(_.dependsOn(`quill-test-kit`.jvm(scala213Version) % "test->test"))
    .scala3Row()
    .settings(Databases.testsNeed(Databases.sqliteReady) *)
    .settings(commonSettings *)
    .settings(jdbcTestingSettings *)
    .settings(noPublishSettings *)
    .dependsOn(`quill-jdbc` % "compile->compile;test->test")
    .enablePlugins(MimaPlugin)

lazy val `quill-jdbc-test-sqlserver` =
  projectMatrix
    .scala2Row(_.dependsOn(`quill-test-kit`.jvm(scala213Version) % "test->test"))
    .scala3Row()
    .settings(Databases.testsNeed(Databases.sqlServerReady) *)
    .settings(commonSettings *)
    .settings(jdbcTestingSettings *)
    .settings(noPublishSettings *)
    .dependsOn(`quill-jdbc` % "compile->compile;test->test")
    .enablePlugins(MimaPlugin)

ThisBuild / libraryDependencySchemes += "org.typelevel" %% "cats-effect" % "always"
lazy val `quill-doobie` =
  projectMatrix
    .scala2Row(_.dependsOn(`quill-sql-test`.jvm(scala213Version) % "test->test"))
    .scala3Row(_.dependsOn(`quill-jdbc`.jvm(scala3Version) % "test->test"))
    .settings(Databases.testsNeed(Databases.postgresReady) *)
    .settings(commonSettings *)
    .settings(jdbcTestingSettings *)
    .settings(
      libraryDependencies ++= Seq(
        "org.typelevel" %% "doobie-core"     % "1.0.0-RC14",
        "org.typelevel" %% "doobie-postgres" % "1.0.0-RC14" % Test
      )
    )
    .dependsOn(`quill-jdbc` % "compile->compile")
    .enablePlugins(MimaPlugin)

lazy val `quill-zio` =
  projectMatrix
    .scala2Row(_.dependsOn(`quill-core`.jvm(scala213Version) % "compile->compile;test->test"))
    .scala3Row(_.dependsOn(`quill-sql`.jvm(scala3Version) % "compile->compile;test->test"))
    .settings(commonSettings *)
    .settings(
      Test / fork := true,
      libraryDependencies ++= Seq(
        "dev.zio" %% "zio"         % Version.zio,
        "dev.zio" %% "zio-streams" % Version.zio
      )
    )
    .enablePlugins(MimaPlugin)

lazy val `quill-jdbc-zio` =
  projectMatrix
    .scala2Row()
    .scala3Row(_.dependsOn(`quill-sql`.jvm(scala3Version) % "test->test"))
    .settings(Databases.testsNeed(Databases.postgresReady, Databases.mysqlReady, Databases.sqlServerReady, Databases.oracleReady, Databases.sqliteReady) *)
    .settings(commonSettings *)
    .settings(jdbcTestingSettings *)
    .settings(
      libraryDependencies ++= Seq(
        // Needed for PGObject in JsonExtensions but not necessary if user is not using postgres
        "org.postgresql" % "postgresql" % "42.7.15" % "provided",
        "dev.zio"       %% "zio-json"   % "1.1.3"
      ),
      Test / testGrouping := Def.uncached {
        val environment = (Test / envVars).value
        (Test / definedTests).value map { test =>
          if (test.name.endsWith("IntegrationSpec"))
            Tests.Group(
              name = test.name,
              tests = Seq(test),
              runPolicy = Tests.SubProcess(
                ForkOptions().withEnvVars(environment).withRunJVMOptions(Vector("-Xmx200m"))
              )
            )
          else
            Tests.Group(
              name = test.name,
              tests = Seq(test),
              runPolicy = Tests.SubProcess(ForkOptions().withEnvVars(environment))
            ) // .withRunJVMOptions(Vector("-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=5005"))
        }
      }
    )
    .dependsOn(`quill-zio` % "compile->compile;test->test")
    .dependsOn(`quill-sql` % "compile->compile")
    .dependsOn(`quill-jdbc` % "compile->compile;test->test")
    .enablePlugins(MimaPlugin)

lazy val `quill-caliban` =
  projectMatrix
    .jvmPlatform(scalaVersions = Seq(scala3Version))
    .settings(Databases.testsNeed(Databases.postgresReady) *)
    .settings(commonSettings *)
    .settings(
      Test / fork := true,
      libraryDependencies ++= Seq(
        "com.github.ghostdogpr" %% "caliban-quick"          % "3.3.0",
        "org.scalatest"         %% "scalatest-mustmatchers" % "3.2.20"  % Test,
        "org.postgresql"         % "postgresql"             % "42.7.15" % Test
      )
    )
    .dependsOn(`quill-jdbc-zio` % "compile->compile")
    .enablePlugins(MimaPlugin)

lazy val `quill-spark` =
  projectMatrix
    .jvmPlatform(scalaVersions = Seq(scala213Version))
    .settings(commonNoLogSettings *)
    .settings(
      Test / fork := true,
      libraryDependencies ++= Seq("org.apache.spark" %% "spark-sql" % "4.3.0"),
      excludeDependencies ++= Seq("ch.qos.logback" % "logback-classic")
    )
    .dependsOn(
      `quill-sql`      % "compile->compile",
      `quill-sql-test` % "test->test",
      `quill-core`     % "test->test"
    )
    .enablePlugins(MimaPlugin)

lazy val `quill-cassandra` =
  projectMatrix
    .scala2Row(_.dependsOn(`quill-core`.jvm(scala213Version) % "compile->compile;test->test"))
    .scala3Row(_.dependsOn(`quill-sql`.jvm(scala3Version) % "compile->compile;test->test"))
    .settings(Databases.testsNeed(Databases.cassandraReady) *)
    .settings(commonSettings *)
    .settings(
      Test / fork := true,
      libraryDependencies ++= Seq(
        "com.datastax.oss" % "java-driver-core" % "4.17.0"
      )
    )
    .enablePlugins(MimaPlugin)

lazy val `quill-cassandra-zio` =
  projectMatrix
    .scala2Row()
    .scala3Row()
    .settings(Databases.testsNeed(Databases.cassandraReady) *)
    .settings(commonSettings *)
    .settings(
      Test / fork := true,
      libraryDependencies ++= Seq(
        "dev.zio" %% "zio"         % Version.zio,
        "dev.zio" %% "zio-streams" % Version.zio
      )
    )
    .dependsOn(`quill-cassandra` % "compile->compile;test->test")
    .dependsOn(`quill-zio` % "compile->compile;test->test")
    .enablePlugins(MimaPlugin)

lazy val `quill-cassandra-pekko` =
  projectMatrix
    .jvmPlatform(scalaVersions = Seq(scala213Version))
    .settings(Databases.testsNeed(Databases.cassandraReady) *)
    .settings(commonSettings *)
    .settings(
      Test / fork := true,
      libraryDependencies ++= Seq(
        ("org.apache.pekko" %% "pekko-bom"                  % "2.1.0").pomOnly(),
        "org.apache.pekko"  %% "pekko-connectors-cassandra" % "2.0.0",
        "org.apache.pekko"  %% "pekko-testkit"              % "2.1.0" % Test
      )
    )
    .dependsOn(`quill-cassandra` % "compile->compile;test->test")
    .enablePlugins(MimaPlugin)

lazy val `quill-orientdb` =
  projectMatrix
    .jvmPlatform(scalaVersions = Seq(scala213Version))
    .settings(Databases.testsNeed(Databases.orientDbReady) *)
    .settings(commonSettings *)
    .settings(
      Test / fork := true,
      libraryDependencies ++= Seq(
        "com.orientechnologies" % "orientdb-graphdb" % "3.2.59"
      )
    )
    .dependsOn(
      `quill-sql`  % "compile->compile",
      `quill-core` % "test->test"
    )
    .enablePlugins(MimaPlugin)

lazy val `quill-test-kit` =
  projectMatrix
    .jvmPlatform(scalaVersions = Seq(scala213Version))
    .settings(commonSettings *)
    .settings(noPublishSettings *)
    .dependsOn(
      `quill-sql`,
      `quill-core` % "test->test"
    )
    .enablePlugins(MimaPlugin)

lazy val jdbcTestingLibraries = Seq(
  libraryDependencies ++= Seq(
    ("com.zaxxer"             % "HikariCP"          % "7.1.0").excludeAll(ExclusionRule("org.slf4j")),
    "com.mysql"               % "mysql-connector-j" % "26.10.0"     % Test,
    "com.h2database"          % "h2"                % "2.6.260"     % Test,
    "org.postgresql"          % "postgresql"        % "42.7.15"     % Test,
    "org.xerial"              % "sqlite-jdbc"       % "3.55.0.0"    % Test,
    "com.microsoft.sqlserver" % "mssql-jdbc"        % "7.4.1.jre11" % Test,
    "com.oracle.ojdbc"        % "ojdbc8"            % "19.3.0.0"    % Test
  ),
  libraryDependencies ++= {
    if (scalaBinaryVersion.value == "2.13") Seq("org.mockito" %% "mockito-scala-scalatest" % "2.2.5" % Test)
    else Seq.empty
  }
)

lazy val excludeFilterSettings = Seq(
  unmanagedSources / excludeFilter := {
    lazy val paths =
      (Test / unmanagedSourceDirectories).value
        .map(dir => dir.getCanonicalPath)

    excludeTests match {
      case ExcludeTests.Include =>
        excludePaths(List.empty)
      case _ =>
        excludePaths(paths)
    }
  }
)

lazy val jdbcTestingSettings = excludeFilterSettings ++ jdbcTestingLibraries ++ Seq(
  Test / fork := true
)

def excludePaths(paths: Seq[String]) = {
  def isBasePathExcluded(path: String) =
    paths.exists { srcDir =>
      path.contains(srcDir)
    }
  def isKeptOverride(path: String): Boolean =
    excludeTests match {
      case ExcludeTests.KeepSome(regex) =>
        def keepFilter(path: String) = {
          val keep =
            path.matches(regex) ||
              path.contains("zio/quill/context/sql/base") ||
              path.contains("zio/quill/context/sql/ProductSpec") ||
              path.contains("TestContext") ||
              path.contains("package.scala") ||
              path.contains("oracle.scala") ||
              path.contains("zio/quill/UpperCaseNonDefault") ||
              path.contains("zio/quill/base") ||
              path.contains("zio/quill/TestEntities") ||
              path.contains("zio/quill/context/sql/TestEncoders") ||
              path.contains("zio/quill/context/sql/TestDecoders") ||
              path.contains("zio/quill/context/sql/encoding/ArrayEncodingBaseSpec") ||
              path.contains("EncodingSpec")
          if (keep) println(s"KEEPING: ${path}")
          keep
        }
        keepFilter(path)
      case _ => false
    }
  new SimpleFileFilter(file => {
    val exclude = isBasePathExcluded(file.getCanonicalPath) && !isKeptOverride(file.getCanonicalPath)
    if (exclude) println(s"Excluding: ${file.getCanonicalPath}")
    exclude
  })
}

val scalaCollectionCompatVersion = "2.14.0"

lazy val loggingSettings = Seq(
  libraryDependencies ++= Seq(
    "ch.qos.logback" % "logback-classic" % "1.6.10" % Test
  )
)

lazy val basicSettings = excludeFilterSettings ++ Seq(
  Test / testOptions += Tests.Argument("-oI"),
  libraryDependencies ++= Seq(
    "org.scalatest"           %% "scalatest"               % "3.2.20" % Test,
    "org.scala-lang.modules"  %% "scala-collection-compat" % scalaCollectionCompatVersion,
    "com.google.code.findbugs" % "jsr305"                  % "3.0.2"  % Provided // just to avoid warnings during compilation
  ) ++ {
    if (debugMacro && scalaBinaryVersion.value == "2.13")
      Seq(
        "org.scala-lang" % "scala-library"  % scalaVersion.value,
        "org.scala-lang" % "scala-compiler" % scalaVersion.value,
        "org.scala-lang" % "scala-reflect"  % scalaVersion.value
      )
    else Seq.empty
  } ++ {
    CrossVersion.partialVersion(scalaVersion.value) match {
      case Some((2, _)) => Seq(compilerPlugin("com.olegpy" %% "better-monadic-for" % "0.3.1"))
      case _            => Seq.empty
    }
  },
  Test / unmanagedClasspath ++= (Test / resourceDirectory).value.classpath(using fileConverter.value),
  javacOptions := Seq("-source", "11", "-target", "11"),
  // Scala 3.8+ only targets Java 17 and later
  scalacOptions += {
    if (scalaBinaryVersion.value == "3") "-release:17" else "-release:11"
  },
  scalacOptions ++= Seq(
    "-encoding",
    "UTF-8",
    "-feature",
    "-deprecation",
    "-unchecked",
    "-Ywarn-dead-code",
    "-Ywarn-numeric-widen",
    "-Ywarn-value-discard",
    "-Ypatmat-exhaust-depth",
    "40"
  ),
  scalacOptions ++= {
    CrossVersion.partialVersion(scalaVersion.value) match {
      case Some((2, 13)) =>
        Seq("-Ypatmat-exhaust-depth", "40")
      case _ => Seq.empty
    }
  },
  Test / testForkedParallel                        := false,
  scoverage.ScoverageKeys.coverageMinimumStmtTotal := 96,
  scoverage.ScoverageKeys.coverageFailOnMinimum    := false
)

lazy val commonNoLogSettings = basicSettings
lazy val commonSettings      = basicSettings ++ loggingSettings

lazy val noPublishSettings = Seq(
  publish         := {},
  publishLocal    := {},
  publishM2       := {},
  publishArtifact := false
)

lazy val docs = project
  .in(file("zio-quill-docs"))
  .settings(scalaVersion := scala213Version)
  .enablePlugins(WebsitePlugin)
  .settings(coverageEnabled := false)
  .settings(
    moduleName := "zio-quill-docs",
    scalacOptions -= "-Yno-imports",
    scalacOptions -= "-Xfatal-warnings",
    scalacOptions += "-Xlog-implicits",
    libraryDependencies ++= Seq("dev.zio" %% "zio" % Version.zio) ++ {
      CrossVersion.partialVersion(scalaVersion.value) match {
        case Some((2, _)) => Seq(compilerPlugin("com.olegpy" %% "better-monadic-for" % "0.3.1"))
        case _            => Seq.empty
      }
    },
    projectName    := "ZIO Quill",
    mainModuleName := (`quill-core`.jvm(scala213Version) / moduleName).value,
    // With Scala 2.12, these projects doc isn't compiling.
    ScalaUnidoc / unidoc / unidocProjectFilter := inAnyProject -- inProjects(
      (Seq(`quill-engine`, `quill-core`, `quill-orientdb`, `quill-doobie`).flatMap(_.projectRefs) :+
        `quill-util`.jvm(scala3Version)) *
    ),
    projectStage := ProjectStage.ProductionReady,
    readmeBanner :=
      """|<p align="center">
         |  <img src="https://raw.githubusercontent.com/getquill/quill/master/quill.png">
         |</p>
         |""".stripMargin,
    readmeAcknowledgement :=
      """|The project was created having Philip Wadler's talk ["A practical theory of language-integrated query"](https://www.infoq.com/presentations/theory-language-integrated-query) as its initial inspiration. The development was heavily influenced by the following papers:
         |
         |* [A Practical Theory of Language-Integrated Query](https://homepages.inf.ed.ac.uk/slindley/papers/practical-theory-of-linq.pdf)
         |* [Everything old is new again: Quoted Domain Specific Languages](https://homepages.inf.ed.ac.uk/wadler/papers/qdsl/qdsl.pdf)
         |* [The Flatter, the Better](https://db.inf.uni-tuebingen.de/staticfiles/publications/the-flatter-the-better.pdf)""".stripMargin,
    readmeMaintainers :=
      """|- @deusaquilus (lead maintainer)
         |- @fwbrasil (creator)
         |- @jilen
         |- @juliano
         |- @mentegy
         |- @mdedetrich
         |
         |### Former maintainers:
         |
         |- @gustavoamigo
         |- @godenji
         |- @lvicentesanchez
         |- @mxl
         |
         |You can notify all current maintainers using the handle `@getquill/maintainers`.""".stripMargin
  )
