package io.mutastic.api;

import java.nio.file.Path;
import java.util.List;

/// A build tool mutastic reads a project's setup from, found with [java.util.ServiceLoader]: each
/// is asked in turn whether a directory is one of its builds.
@Internal
public interface BuildTool {
  /// `Gradle`: how messages name it.
  String name();

  /// The files that make a directory one of its builds, as a person would look for them:
  /// `settings.gradle(.kts) or build.gradle(.kts)`.
  String buildFiles();

  /// Whether `directory` is one of its builds.
  boolean recognises(Path directory);

  /// The same tool, giving its build these arguments on each call: reading the setup, the modules
  /// and the dependents. They never reach the tests.
  default BuildTool withArguments(BuildArguments arguments) {
    return this;
  }

  /// The arguments its build gets.
  default BuildArguments arguments() {
    return BuildArguments.NONE;
  }

  /// The first of `arguments` that fights how mutastic drives the build, and why: empty when
  /// there's none.
  ///
  /// @param suite the test suite the run is of
  default java.util.Optional<BuildArguments.Refused> refused(List<String> arguments, String suite) {
    return java.util.Optional.empty();
  }

  /// Where a module keeps mutastic's run record, logs and reports, so each module keeps its own:
  /// `build/mutastic` for the build in `directory`, `build/mutastic/data` for `:data`.
  Path workDirectory(Path directory, String module);

  /// The modules whose tests can reach `module`'s code: the ones that depend on it, directly or
  /// through others, in the tool's own names for them (`:app`).
  default List<String> dependents(Path directory, String module, Path workDirectory) {
    return List.of();
  }

  /// Says, before mutastic makes anything for it, that `module` isn't one of the build's, when
  /// that's known without building: so a mistyped name leaves no directory behind.
  ///
  /// @param module `:` for the build in `directory`, else the module as the tool names it
  /// @param typed the directory as the person would type it, for the commands a failure suggests
  /// @throws SetupFailed when `module` isn't one of the build's, saying which modules are
  default void checkModule(Path directory, String module, String typed) {}

  /// The command that runs one test of the request's suite in its build, as the person would type
  /// it from where they are, to see it fail there: empty when the tool can't name one test.
  ///
  /// @param test the test as mutastic names it: `com.example.PricingTest#bigOrders`, or a class
  default java.util.Optional<String> testCommand(Request request, String test) {
    return java.util.Optional.empty();
  }

  /// A `mutastic` command as this tool's build plugin runs it, as the docs show it: `./gradlew
  /// :core:mutasticRun -Pmutastic.threshold=70`. Empty when the tool has no plugin.
  default java.util.Optional<String> pluginCommand(PluginCommand command) {
    return java.util.Optional.empty();
  }

  /// A setting in this tool's build file, as the plugin takes it: `mutastic { threshold = 70 }`.
  /// Empty when the tool has no plugin.
  default java.util.Optional<String> pluginSetting(PluginSetting setting) {
    return java.util.Optional.empty();
  }

  /// A `mutastic` command for a build plugin to run.
  ///
  /// @param command the command, `run` or `verify`
  /// @param module the module, `:core`, or empty for the build in the directory
  /// @param directory the directory as typed, or empty for where the person is
  /// @param mutant the mutant's id, or empty
  /// @param properties each option as a plugin property after `mutastic.`: `threshold=70`,
  ///   `confirmCatches`, `suggestions=false`
  record PluginCommand(
      String command, String module, String directory, String mutant, List<String> properties) {
    /// Copies `properties`, so a list changed later doesn't change the command.
    public PluginCommand {
      properties = List.copyOf(properties);
    }
  }

  /// A setting in a build file, as an option's example gives it.
  ///
  /// @param name the property, `threshold`
  /// @param value its value as the example gives it
  /// @param list whether it's a list, given one item
  /// @param flag for a flag, whether it's on: empty for any other setting
  record PluginSetting(String name, String value, boolean list, java.util.Optional<Boolean> flag) {}

  /// How `mutastic run` names `directory`, a directory one of its builds is in: by default the
  /// build in it, as a build that runs from any of its directories is named.
  default Address address(Path directory) {
    return new Address(directory, ":");
  }

  /// A build's directory, and a module of it: `:` for the build in the directory itself.
  record Address(Path directory, String module) {}

  /// The module of the build in `build` whose directory is `directory`, below it, as the tool names
  /// it: by default each directory between them a level of the module's path, as Gradle names
  /// `libs/core` `:libs:core`.
  default String moduleAt(Path build, Path directory) {
    var below = build.relativize(directory).toString().replace(java.io.File.separatorChar, ':');
    return ":" + below;
  }

  /// The module's code and tests, and how its build runs them.
  ///
  /// @param module `:` for the build in `directory`, else the module as the tool names it
  /// @param typed the directory as the person would type it, for the commands a failure suggests
  /// @throws SetupFailed when the build can't be read, saying what to do instead
  Project read(Path directory, String module, Path workDirectory, String typed);

  /// The test suite a run uses unless told otherwise: Gradle's `test` task, Maven's Surefire.
  String DEFAULT_SUITE = "test";

  /// What to read: a module of the build in `directory`, and which of its test suites.
  ///
  /// @param module `:` for the build in `directory`, else the module as the tool names it
  /// @param typed the directory as the person would type it, for the commands a failure suggests
  /// @param suite a Gradle `Test` task by name, or Maven's `integration-test` (Failsafe); else
  ///   [#DEFAULT_SUITE]
  record Request(Path directory, String module, Path workDirectory, String typed, String suite) {}

  /// What reading a module builds, for progress to show while it does: the tool's task as a person
  /// would name it (`gradle testClasses`), and the log the tool writes as it goes.
  ///
  /// @param note said before it builds: which tool runs, when it isn't the build's own wrapper
  record Building(String task, Path log, java.util.Optional<String> note) {
    /// A build with nothing to say first, as when the project's own wrapper runs it.
    public Building(String task, Path log) {
      this(task, log, java.util.Optional.empty());
    }
  }

  /// What [#read(Request)] will build, and where its log is; empty for a tool that says nothing as
  /// it goes.
  default java.util.Optional<Building> building(Request request) {
    return java.util.Optional.empty();
  }

  /// The module's code and the tests of one of its suites, and how its build runs them. A tool with
  /// one suite has only [#DEFAULT_SUITE].
  ///
  /// @throws SetupFailed when the build has no such suite, saying which it has
  default Project read(Request request) {
    if (!request.suite().equals(DEFAULT_SUITE)) {
      throw new SetupFailed(
          SetupFailed.UNKNOWN_SUITE,
          "%s builds have one test suite, test, not %s".formatted(name(), request.suite()));
    }
    return read(request.directory(), request.module(), request.workDirectory(), request.typed());
  }

  /// The module's code and tests from `setup`, a file in [ProjectSetup]'s format the build already
  /// wrote: for an entry point inside the build, such as a build plugin, which needn't run it
  /// again. Named as [#read(Path, String, Path, String)] names it, so their runs compare.
  Project read(Path directory, String module, Path setup);

  /// The build couldn't be read: the message says what to do instead.
  final class SetupFailed extends RuntimeException {
    @java.io.Serial private static final long serialVersionUID = 1L;

    /// What a build says when it has no suite of that name, from its log: the line after `mutastic:
    /// no test suite `, if it said so.
    public static java.util.Optional<SetupFailed> noSuite(java.util.stream.Stream<String> log) {
      var marker = "mutastic: no test suite ";
      return log.filter(line -> line.contains(marker))
          .findFirst()
          .map(line ->
              new SetupFailed(
                  UNKNOWN_SUITE, line.substring(line.indexOf(marker) + "mutastic: ".length())));
    }

    /// For someone who ran a command that names a mutant from somewhere else.
    public static final String ID_HINT =
        "A mutant's id belongs to the project its run was on. If yours came from "
            + "another project, run the command that run printed: it names the project's directory"
            + " and module.";

    /// What the `run-failed` event calls a suite the build hasn't got.
    public static final String UNKNOWN_SUITE = "unknown-suite";

    /// What went wrong, as the `run-failed` event names it: `build-fails`, `module-missing`.
    private final String code;

    /// `message`, under the code `setup`.
    public SetupFailed(String message) {
      this("setup", message);
    }

    /// @param code what went wrong, as the `run-failed` event names it, in lower case and dashes
    public SetupFailed(String code, String message) {
      super(message);
      this.code = code;
    }

    /// What went wrong, as the `run-failed` event names it: `build-fails`, `module-missing`.
    public String code() {
      return code;
    }
  }
}
