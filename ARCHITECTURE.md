# Architecture

How mutastic is built, for people working on it. To use it, see the [documentation](https://docs.mutastic.io/); for the conventions the code is held to, [AGENTS.md](AGENTS.md).

## How a run works

1. **Setup.** mutastic runs your build with its own code loaded, which compiles the code and tests and records what the tests would run with: their JDK, JVM arguments, working directory and classpath. For Gradle that's an init script reading the `test` task; for Maven, an extension (`-Dmaven.ext.class.path`) reading Surefire's settings after `mvn test-compile`. Your build files are not changed. The build's other modules on that classpath are recorded apart from its libraries, and the worker loads them with the module's own classes, as one may look this module's classes up by name (`Class.forName`), which on the build's one classpath it can.
2. **Mutants.** The engine reads your class files with the JDK's ClassFile API (`java.lang.classfile`, final in JDK 24) and finds every mutation site, for each operator the run uses: mutastic's own (`BuiltIn`), its stream rules, and any a plugin adds (`Mutator`, as Java or as a rules file, and `ClassMutator` for a change to a class as a whole). A mutant's id is made from its method, site and change, so a new operator never changes the ids of the others.
3. **Coverage.** A test worker starts on your project's JDK and runs every test once, with each line instrumented. This records which tests reach which lines, and doubles as a check that the tests pass. Every worker, this one and each mutant's, gets the same seed for the property-testing frameworks that take one from outside (`PropertyLibraries`, in the engine's test frameworks part, which a run reports as `PropertyTests`), so a property draws the same inputs for every mutant, in every run; each framework shrinks as the build has it, in every run, as a test can check what a failure shrank to, and a catch names the input it failed on (`CaughtInput`).
4. **Mutants, side by side.** For each mutant, the engine sends the changed class to a worker. The worker runs only the tests that reach that line, fastest first, and stops at the first failure. Classes load once per worker and each mutant is swapped in with class redefinition, so nothing is restarted between mutants. A redefinition costs more than a quick test, so a mutant stays in place until the next command: the next mutant of the same class goes straight in its place, and anything else puts the build's class back first. A redefinition walks every class the JVM has loaded, and a worker only gains them, since a test in a package production code also uses is defined in the production loader as a renamed copy each run, but where a copy would break it, as the test classes' bytecode shows (a test class in another package refers to it, or a string or a name read at run time names it, or the code under test, which reads names, may be handed it) it runs by its own name: so once the time lost to slower swaps comes to what a new worker costs, the worker says so and the next mutant starts one (`Aging`). As with a killed worker, nothing it held is carried over. Redefinition never reruns a static initialiser, so a line the coverage pass saw run only while its class was loading (a table parsed into a static field) is the exception: that mutant runs in a fresh class loader, against every test that reaches its class. A plugin's change to a class as a whole is the other: what reads an annotation keeps what it read (a `Validator`, a Spring context), and a class rewritten from source may have methods the loaded one hasn't, so it always runs in a fresh class loader, and coverage can't say which tests matter when a test that's refused never runs a line of the method, so an annotation's runs against every test. A worker that takes too long is killed and replaced: a mutant can turn a loop into one that never ends. Tests in a framework that loads the app in its own class loader (`@QuarkusTest`) run in the worker's framework mode: the framework loads the project's classes from the classpath, the worker's agent hands it the instrumented or mutated bytes as it defines them, and redefines its copies for each mutant after that.

   Several workers run at once (`--workers`, by default half the cores, at most 4), each its own JVM, as Gradle's parallel test forks are. Results are reported in source order whatever order they finish in. Workers side by side can get in each other's way: tests that use a fixed port collide, and tests that share a lock, a database or a slow start (a Spring context) run slower than they did alone. So neither a catch caused by a port in use nor a timeout is trusted: that mutant runs again on its own once the others are done. Each worker has a temporary directory of its own (`java.io.tmpdir`, unless the project's JVM arguments name one), deleted once the worker has gone, because a worker killed mid-test leaves what that test made. Processes a test started and left running end with the worker too, unless they have detached themselves.

The same run serves three entry points. The `mutastic` command reads the build from outside, through the build tool. The Gradle and Maven plugins read it from inside the build, write the same setup, and run the `mutastic` command on it in a JDK 25 process of their own, since the build itself may run on 17.

## Modules

| Module | JDK | What it does |
|---|---|---|
| `mutastic-annotations` | 17 | `@DoNotMutate` and `@DoMutate`, for your code: nothing else of mutastic's |
| `mutastic-api` | 25 | The result model every other module shares: a project, its mutants and their results |
| `mutastic-engine` | 25 | Finds, applies and verifies mutants; coverage; runs the worker |
| `mutastic-worker` | 17 | Runs your tests on your JDK; a Java agent for swapping classes |
| `mutastic-report` | 25 | The formats: for people, for agents, JSON Lines, and the report files; and the output kit they and the CLI are drawn with (`io.mutastic.output`) |
| `mutastic-gradle` | 25 | Reads a Gradle build's setup, with an init script; a `BuildTool` |
| `mutastic-maven` | 25 | Reads a Maven build's setup, with the extension; a `BuildTool` |
| `mutastic-maven-extension` | 17 | Runs inside your Maven build and writes what Surefire would run |
| `mutastic-cli` | 25 | The `mutastic` command: finds the build tool, runs the engine, picks the format |
| `mutastic-gradle-plugin` | 17 | The Gradle plugin: writes a module's setup from inside the build, then runs the `mutastic` command on it |
| `mutastic-maven-plugin` | 17 | The Maven plugin: writes a module's setup from inside the build, then runs the `mutastic` command on it |
| `mutastic-plugins` | 25 | The operators mutastic makes as plugins, built only on `mutastic-api`, as anyone's would be. A jar in the distribution's `plugins` directory, not on its classpath, and on Maven Central for a build to fetch |

## Boundaries

`ArchitectureTest` (in `mutastic-cli`'s tests, which see every module) enforces the module boundaries, rather than leaving them to be described:

- `mutastic-api` depends on nothing of mutastic's.
- The engine knows nothing of output, and the report module knows only the result model.
- A part of the engine in a package of its own, such as `io.mutastic.engine.tests` (the test frameworks a worker runs: the JUnit Platform, TestNG, JUnit 4's vintage engine, Quarkus) or `io.mutastic.engine.kotlin` (what kotlinc writes that isn't in the source: data class methods, `lateinit` checks, default-argument stand-ins, coroutine state, Compose's machinery), knows nothing of the engine's core or of another part: the core uses each through its entry, such as `TestFrameworks`. What the parts share about code (what an instruction takes off the stack, the instructions after a place, where a class's source is) is `io.mutastic.engine.code`, which every part may use and which names nothing else of the engine.
- The output kit, `io.mutastic.output` (colour roles, glyphs and labels; escaping and the agent's fence; JSON and the events' envelope; the progress block, its bar and heartbeat; help's layout; an error's remedies and a command line corrected), knows nothing of mutastic: no mutants, cards or scores, only the JDK. It's carved out for the other tools in the family to share, and moves to a library of their own when the first of them uses it. `Nearest`, the rule for a close name, stands on the JDK alone too, and moves with it.
- Build tools know only the api, and nothing names a build tool: the CLI finds them with `ServiceLoader`.
- Build reading is carved out too: the build tools, the plugins and the Maven extension, which write the setup file, use only the api's build types (`BuildTool`, `BuildArguments`, `BuildErrors`, `BuildJava`, `Wrappers`, `Modules`, `Project`, `ProjectSetup`, `TestSelection`, `RealPath`, `Nearest`), and those depend on nothing else of the api's: no mutants, results or scores. They move as one when another tool in the family first reads a build.
- The worker and the Maven extension stand alone: they run inside the project's own JVM and build.
- Nothing depends on `mutastic-annotations`, which is matched by simple name.
- No regex group is read by number.

## One declaration for each option

Every option the CLI takes is declared once, in `mutastic-cli`'s `Options`. The parser reads it, `--help` is written from it, the build plugins' `mutastic.` properties are read back through it, and so is the docs' command reference (`docs/src/data/commands.json`, from `./gradlew :mutastic-cli:exportDocsModel`). The build fails when the committed reference and the code disagree, and when any command the docs show doesn't parse.
