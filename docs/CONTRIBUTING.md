---
id: how-to-contribute
title: "How to Contribute?"
---

Instructions on how to contribute to Quill project.

## Building the project

You need [sbt](https://www.scala-sbt.org/), [Docker](https://docs.docker.com/engine/installation/) with Docker Compose,
and the database clients `psql`, `mysql` and `sqlite3`. The tests read the database addresses from environment variables:

```bash
export CASSANDRA_HOST=127.0.0.1
export CASSANDRA_PORT=19042
export CASSANDRA_CONTACT_POINT_0=127.0.0.1:19042
export CASSANDRA_DC=datacenter1
export MYSQL_HOST=127.0.0.1
export MYSQL_PORT=13306
export MYSQL_PASSWORD=root
export POSTGRES_HOST=127.0.0.1
export POSTGRES_PORT=15432
export POSTGRES_PASSWORD=postgres
export SQL_SERVER_HOST=127.0.0.1
export SQL_SERVER_PORT=11433
export ORIENTDB_HOST=127.0.0.1
export ORIENTDB_PORT=12424
export ORACLE_HOST=127.0.0.1
export ORACLE_PORT=11521
```

When you run the tests of a module, sbt starts the containers of the databases it needs and loads the test schemas.
On Apple Silicon, `export COMPOSE_FILE=docker-compose-m1.yml` so that Docker Compose uses the ARM images.

## Building Scala.js targets

The Scala.js targets are disabled by default, use `sbt "project quill-with-js"` to enable them.
The CI build also sets this `project quill-with-js` to force the Scala.js compilation.

## Changing database schema

The schema is loaded once per container. After changing a schema file, run `docker compose down` so that the next test
run starts fresh containers.

## Tests

### Running tests

Run all tests:
```bash
sbt test
```

Run all tests in specific sub-project:
```bash
sbt quill-jdbc-zio/test
```

Run specific test in specific sub-project:
```bash
sbt "quill-sql-test/testOnly zio.quill.context.sql.SqlQuerySpec"
```

## Pull Request

In order to contribute to the project, just do as follows:

1. Fork the project
2. Build it locally
3. Code
4. Compile (file will be formatted)
5. Run the tests through `sbt test`
6. If you made changes in *.md files, run `sbt docs/mdoc` to validate them
7. If everything is ok, commit and push to your fork
8. Create a Pull Request, we'll be glad to review it

## File Formatting 

[scalafmt](https://scalameta.org/scalafmt/) is used as file formatting tool in this project.
Every time you compile the project in sbt, file formatting will be triggered. To manually format
the Quill codebase, run the following command:
```
scalafmt --config .scalafmt.conf
```

## Notes About Git

As you are working on a branch fixing a Quill problem, there will likely be additional changes merged
to the main Quill repo (i.e. getquill/quill) before you finish. The solution to this is to squash your commits, 
and then to replay them on top of the latest changes that have been made to the main Quill repo.

The steps to do that are the following:
1) Squash your commits via an interactive git rebase (see [here](https://medium.com/@slamflipstrom/a-beginners-guide-to-squashing-commits-with-git-rebase-8185cf6e62ec)).
2) If you have not already, add an 'upstream' remote to your repository:
   ```
   git remote add upstream 'git@github.com:getquill/quill.git'
   ``` 
3) Do a git Pull + Rebase from the upstream:
   ```
   git pull --rebase upstream master
   ```

Once you have resolved any conflicts that may have arisen from the rebase, your
branch will be capable of becoming a pull-request.

## Debugging using IntelliJ

[IntelliJ](https://www.jetbrains.com/idea/) has a comprehensive debugger that also works with macros which is very
helpful when working on Quill. There are two ways to debug Quill macros using IntelliJ. The first way is to launch SBT in 
debug mode and use IntelliJ to remote debug it. The second way is to launch a debug session 
from IntelliJ from the "Run/Debug Configurations" menu.

### Debug Macros by Remote Debugging SBT

In order to use the debugger you need to run sbt manually so follow the instructions 
[here](#building-the-project) first. After this you need to edit `build.sbt` to disable
forking when running tests, this is done by changing `fork := true` to `fork := false` for the tests you want to run.

After this you need to launch sbt with `sbt -jvm-debug 5005`. Note that since the JVM is no longer forked in tests its
recommended to launch sbt with additional memory, i.e. `sbt -jvm-debug 5005 -mem 4096` otherwise sbt may complain about
having memory issues.

Then in IntelliJ you need to
[add a remote configuration](https://www.jetbrains.com/help/idea/run-debug-configuration-remote-debug.html). The default
parameters will work fine (note that we started sbt with the debug port `5005` which is also the default debug port
in IntelliJ). After you have added the configuration you should be able to start it to start debugging! Feel to free
to add breakpoints to step through the code.

Note that its possible to debug macros (you can even
[evaluate expressions](https://www.jetbrains.com/help/idea/evaluating-expressions.html) while paused inside a macro),
however you need to edit the macro being executed after every debug run to force the macro to recompile since macro
invocations are cached on a file basis. You can easily do this just by adding new lines.

### Debug Macros by Launching a Session

Firstly, you will need to build Quill with some additional dependencies that include the file `scala.tools.nsc.Main`.
You can do this adding the argument `-DdebugMacro=true` to the sbt launcher. You can do this in the IntelliJ SBT
menu:

![IntelliJ-SBT-Settings.png](etc/IntelliJ-SBT-Settings.png)

In IntelliJ, go to `Run -> Edit Configurations...` click on the Plus (i.e. `+`) button (or `Add New Configuration`) 
and select `Application`. Then enter the following settings:

```
Main Class: scala.tools.nsc.Main
VM Options: -Dscala.usejavacp=true
Program Arguments: -cp zio.quill.MySqlTest.scala /home/me/projects/quill/quill-sql/src/main/scala/zio/quill/MySqlTest.scala
Use classpath of module: quill-sql
Before launch:
Build, no error check (make sure to set this since you will frequently want to debug the macros even if the build fails)
```

It should look like this:
![IntelliJ-Run-Debug-Config.png](etc/IntelliJ-Run-Debug-Config.png)

> NOTE In this example, our entry-point into Quill-macro-debugging is `MySqlTest.scala`.
> In our IntelliJ application configuration this file name is being explicitly specified.<br /> 
> If you wish to easily be able to macro-debug multiple entry-point files, an alternative method would be to
> use some IntelliJ variables to automatically pass whatever file is currently selected. You can do this by using
> the configuration:
> ```
> -cp $FileFQPackage$$FileName$ $FilePath$
> ```
> Also, instead of specifying the path segment `/home/me/projects/quill/` you can use `$ProjectFileDir$`

Then create a file `quill-sql/src/main/scala/zio/quill/MySqlTest.scala` that has the code you wish to debug.
For example:
```scala
object MySqlTest {

  val ctx = new SqlMirrorContext(PostgresDialect, Literal)
  import ctx._

  case class Person(name: String, age:Int)

  def main(args:Array[String]):Unit = {    
    val q = quote {
      query[Person].filter(p => p.name == "Joe")
    }
    println( run(q).string )
  }
}
```

Set a breakpoint anywhere in the Quill codebase and run this configuration from the top-right menu shortcut:
![IntelliJ-Debug-App-Launcher](etc/IntelliJ-Debug-App-Launcher.png)

## Additional Debug Arguments

Some additional arguments you can add to your compiler's VM args provide insight into Quill's compilation:

```
-DdebugMacro=true                              // Enables libraries needed to debug via an IntelliJ Application session (default=false)
-DexcludeTests=false                           // Excludes testing code from being build. Useful during development times that require rapid iteration
-Dquill.macro.log.pretty=true                  // Pretty print the SQL Queries that Quill produces (default=false)
-Dquill.macro.log=true                         // Enable/Disable printing of the SQL Queries Quill generates during compile-time (default=true)
-Dquill.trace.enabled=true                     // Global switch that Enables/Disables printing of Quill ASTs during compilation (default=false)
-Dquill.trace.color=true                       // Print Quill ASTs in color (default=false) 
-Dquill.trace.opinion=false                    // Print the parts of Quill ASTs not directly used in the main transformation phases (called Opinions).  (default=false) 
-Dquill.trace.ast.simple=true                  // Print the raw Quill ASTs elements or a more compact view of the AST code (think `show` vs `showRaw` in Scala macros). (default=true) 
-Dquill.trace.types=sql,standard,alias,norm    // What parts of the Quill transformations to print during compilation?
```

In IntelliJ, add them in the SBT settings if your are compiling using SBT:
![IntelliJ-SBT-Settings-Additional.png](etc/IntelliJ-SBT-Settings-Additional.png)

## 'Trick' Debugging via the Dynamic Query API

Since typically the Quill Query Normalizations and Tokenizations run during compile-time,
break-point debugging them requires one of the above two steps. However, you can 'trick'
Quill into running these during compile time by using the `.dynamically` keyword.

For example say you have a query that looks like this, and you would like to see
what happens to the AST in the `ExpandDistinct` phase.
```scala
val q = quote { query[Person].distinct.map(p => p.name) }
val output = run(q)
```
Change the quotation to be dynamic:
```scala
val output = run(q.dynamically)
```
Since the query is now dynamic, you can set a breakpoint in the ExpandDistinct
class and it will be hit during the runtime of your application.

#### Alternate Method

In situations where the .dynamically keyword is not available, e.g. when the 
quoted construct is not a query, add a type annotation to the variable holding the
quotation and this will effectively cause the same behavior.

```scala
val q = quote { query[Person].distinct.map(p => p.name) }
val output = run(q)
```
Add a type annotation which will cause it to be dynamic
```scala
val q: Quoted[Query[String]] = quote { query[Person].distinct.map(p => p.name) }
```
Same as before, since the query is now dynamic, you can set a breakpoint in the ExpandDistinct
class and it will be hit during the runtime of your application.
