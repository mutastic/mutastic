package io.mutastic.maven;

import io.mutastic.api.BuildArguments;
import io.mutastic.api.BuildTool;
import io.mutastic.api.BuildTool.SetupFailed;
import io.mutastic.api.Project;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/// Maven builds, read by running `mvn test-compile` with mutastic's extension (see [MavenSetup]). A
/// module is named by its directory, as `-pl` takes it: `:services/api`.
public final class Maven implements BuildTool {
  private final BuildArguments arguments;

  /// Maven with no arguments for the build.
  public Maven() {
    this(BuildArguments.NONE);
  }

  private Maven(BuildArguments arguments) {
    this.arguments = arguments;
  }

  @Override
  public BuildTool withArguments(BuildArguments given) {
    return new Maven(given);
  }

  @Override
  public BuildArguments arguments() {
    return arguments;
  }

  @Override
  public java.util.Optional<BuildArguments.Refused> refused(List<String> given, String suite) {
    return MavenArguments.refused(given);
  }

  @Override
  public java.util.Optional<String> pluginCommand(PluginCommand command) {
    return java.util.Optional.of(MavenPluginSpelling.command(command));
  }

  @Override
  public java.util.Optional<String> pluginSetting(PluginSetting setting) {
    return java.util.Optional.of(MavenPluginSpelling.setting(setting));
  }

  @Override
  public String name() {
    return "Maven";
  }

  @Override
  public String buildFiles() {
    return "pom.xml";
  }

  @Override
  public boolean recognises(Path directory) {
    return Files.isRegularFile(directory.resolve("pom.xml"));
  }

  /// In the module's own `target`, so `mvn clean` clears it with everything else the build made.
  @Override
  public Path workDirectory(Path directory, String module) {
    return MavenSetup.moduleDirectory(directory, module).resolve("target/mutastic");
  }

  @Override
  public void checkModule(Path directory, String module, String typed) {
    MavenSetup.checkModule(directory, module, typed, arguments);
  }

  /// A module's directory is named from the top of its build, the last directory up with a
  /// `pom.xml`, as `-pl` names it: a module's own build doesn't build the modules it uses.
  @Override
  public Address address(Path directory) {
    var top = directory;
    while (top.getParent() != null && recognises(top.getParent())) {
      top = top.getParent();
    }
    var below = top.relativize(directory).toString().replace(java.io.File.separatorChar, '/');
    return new Address(top, below.isEmpty() ? ":" : ":" + below);
  }

  /// A module is named by its directory from the top of its build, `-pl`'s way: `:libs/core`.
  @Override
  public String moduleAt(Path build, Path directory) {
    return ":" + build.relativize(directory).toString().replace(java.io.File.separatorChar, '/');
  }

  @Override
  public List<String> dependents(Path directory, String module, Path workDirectory) {
    return MavenSetup.dependents(directory, module, workDirectory, arguments);
  }

  @Override
  public Project read(Path directory, String module, Path workDirectory, String typed) {
    return read(new Request(directory, module, workDirectory, typed, DEFAULT_SUITE));
  }

  /// `suite` is `test`, Surefire's, or `integration-test` (or `integrationTest`), Failsafe's.
  @Override
  public Project read(Request request) {
    if (!MavenSetup.SUITES.contains(request.suite())) {
      throw new SetupFailed(
          SetupFailed.UNKNOWN_SUITE,
          "Maven builds have two test suites, test (Surefire) and integration-test (Failsafe), not "
              + request.suite());
    }
    return MavenSetup.read(request, arguments);
  }

  @Override
  public java.util.Optional<String> testCommand(Request request, String test) {
    return java.util.Optional.of(MavenSetup.testCommand(request, test, arguments));
  }

  @Override
  public java.util.Optional<Building> building(Request request) {
    return java.util.Optional.of(MavenSetup.building(request));
  }

  @Override
  public Project read(Path directory, String module, Path setup) {
    return MavenSetup.written(directory, module, setup);
  }
}
