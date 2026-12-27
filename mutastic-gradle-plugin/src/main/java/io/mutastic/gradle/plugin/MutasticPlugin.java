package io.mutastic.gradle.plugin;

import java.io.File;
import java.util.List;
import java.util.Locale;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.attributes.AttributeContainer;
import org.gradle.api.attributes.Bundling;
import org.gradle.api.attributes.Category;
import org.gradle.api.attributes.LibraryElements;
import org.gradle.api.attributes.Usage;
import org.gradle.api.attributes.java.TargetJvmVersion;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.jvm.toolchain.JavaLanguageVersion;
import org.gradle.jvm.toolchain.JavaToolchainService;

/// `id("io.mutastic")`: in each Java or Kotlin Multiplatform project it's applied to (a
/// multiplatform one's JVM target), a task for each of mutastic's commands, `mutasticRun`,
/// `mutasticVerify`, `mutasticExplain` and `mutasticIgnore`, set up by the `mutastic { }` extension
/// and each task's own properties, with `-Pmutastic.<name>` over both for one run.
public abstract class MutasticPlugin implements Plugin<Project> {
  /// The oldest JDK mutastic runs on, for the ClassFile API; a Gradle toolchain, so Gradle finds or
  /// fetches it. The tests still run on the JDK the `test` task uses.
  static final int ENGINE_JDK = 25;

  private static final List<String> COMMANDS = List.of("run", "verify", "explain", "ignore");

  @Override
  public void apply(Project project) {
    var extension = project.getExtensions().create("mutastic", MutasticExtension.class);
    project.getPlugins().withType(JavaPlugin.class, java -> configure(project, extension));
    // A multiplatform module never applies the java plugin: its JVM target is read instead.
    project
        .getPluginManager()
        .withPlugin(KotlinTargets.PLUGIN, kotlin -> configure(project, extension));
  }

  private static void configure(Project project, MutasticExtension extension) {
    defaults(project, extension);
    var command = commandJars(project, extension);
    var setup = writeSetup(project, extension);
    for (String name : COMMANDS) {
      project
          .getTasks()
          .register(
              "mutastic" + name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1),
              MutasticTask.class,
              task -> {
                task.getCommand().set(name);
                task.getSetup().set(setup.flatMap(WriteSetup::getSetup));
                task.getCommandJars().from(command);
                task.from(extension);
                MutasticTask.configure(task, project);
              });
    }
  }

  /// `mutasticWriteSetup`, for the suite the command line's -Pmutastic.suite or the build file
  /// names: it decides which test task the setup reads.
  private static org.gradle.api.tasks.TaskProvider<WriteSetup> writeSetup(
      Project project, MutasticExtension extension) {
    var suite =
        project.getProviders().gradleProperty("mutastic.suite").orElse(extension.getSuite());
    return project
        .getTasks()
        .register(
            "mutasticWriteSetup",
            WriteSetup.class,
            task -> {
              task.getSuite().set(suite);
              WriteSetup.configure(task);
            });
  }

  /// The plugin's defaults, as conventions: what the build file sets replaces them. The threshold
  /// has none, as a run on its new misses alone holds the score only to one that was set: the
  /// command's own default is 80.
  private static void defaults(Project project, MutasticExtension extension) {
    extension.getSuite().convention("test");
    extension.getReports().convention(List.of("json", "html"));
    extension.getConfirmCatches().convention(false);
    extension.getSuggestions().convention(true);
    extension.getToolVersion().convention(project.provider(MutasticPlugin::version));
    // Gradle's toolchains, which the java plugin brings, and the multiplatform one may not.
    project.getPluginManager().apply(org.gradle.api.plugins.JavaBasePlugin.class);
    var toolchains = project.getExtensions().getByType(JavaToolchainService.class);
    extension
        .getJavaLauncher()
        .convention(
            toolchains.launcherFor(spec -> spec.getLanguageVersion().set(engineJdk(project))));
  }

  /// The JDK mutastic runs on: 25, or the project's own JDK when it's newer. A JDK reads class
  /// files only as new as itself, so code compiled on JDK 26 needs mutastic on 26 or later. The
  /// project's is its toolchain's, or without one Gradle's own JDK, which then compiles it.
  static org.gradle.api.provider.Provider<JavaLanguageVersion> engineJdk(Project project) {
    var java = project.getExtensions().getByType(JavaPluginExtension.class);
    var gradles =
        project.provider(
            () -> JavaLanguageVersion.of(org.gradle.api.JavaVersion.current().getMajorVersion()));
    return java.getToolchain()
        .getLanguageVersion()
        .orElse(gradles)
        .map(own -> own.asInt() > ENGINE_JDK ? own : JavaLanguageVersion.of(ENGINE_JDK));
  }

  /// `mutastic`: the `mutastic` command's jars, of the extension's `toolVersion`, from the
  /// project's repositories. Built for 25, as the command runs on.
  private static Configuration commandJars(Project project, MutasticExtension extension) {
    var objects = project.getObjects();
    return project
        .getConfigurations()
        .create(
            "mutastic",
            configuration -> {
              configuration.setCanBeConsumed(false);
              configuration.setDescription("The mutastic command, which mutastic's tasks run");
              configuration.defaultDependencies(dependencies ->
                  dependencies.add(
                      project
                          .getDependencies()
                          .create("io.mutastic:mutastic-cli:" + extension.getToolVersion().get())));
              configuration.attributes(attributes -> jdk25Library(attributes, objects));
            });
  }

  /// A library's jars, for running on JDK 25: what the `mutastic` command is published as.
  private static void jdk25Library(AttributeContainer attributes, ObjectFactory objects) {
    attributes.attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.class, Usage.JAVA_RUNTIME));
    attributes.attribute(
        Category.CATEGORY_ATTRIBUTE, objects.named(Category.class, Category.LIBRARY));
    attributes.attribute(
        LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE,
        objects.named(LibraryElements.class, LibraryElements.JAR));
    attributes.attribute(
        Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.class, Bundling.EXTERNAL));
    attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, ENGINE_JDK);
  }

  /// This plugin's version, from its jar.
  static String version() {
    var version = MutasticPlugin.class.getPackage().getImplementationVersion();
    if (version == null) {
      throw new IllegalStateException("mutastic's Gradle plugin has no version in its jar");
    }
    return version;
  }

  /// `./gradlew` as typed from `here` when the build has a wrapper, else `gradle`; on Windows
  /// `.\gradlew.bat`, which cmd runs as PowerShell does, where `./gradlew` is a cmd error. The
  /// wrapper is the nearest from `root` up to the top of its repository, as mutastic's command line
  /// finds it: a build nested in another shares its wrapper. One that isn't executable, as a
  /// checkout can leave it, is run with `sh`.
  static String gradle(File root, File here) {
    return gradle(root, here, File.separatorChar == '\\');
  }

  static String gradle(File root, File here, boolean windows) {
    var wrapper = wrapper(root, windows ? "gradlew.bat" : "gradlew");
    if (wrapper.isEmpty()) {
      return "gradle";
    }
    var found = wrapper.get();
    var sh = !windows && !found.canExecute() ? "sh " : "";
    var relative = here.toPath().relativize(found.toPath()).toString();
    if (relative.startsWith("..")) {
      return sh + found.getPath();
    }
    return sh + (windows ? ".\\" : "./") + relative;
  }

  /// The nearest `name` from `root` up: no further than the top of the repository `root` is in,
  /// where `.git` is, and no further than `root` outside one.
  private static java.util.Optional<File> wrapper(File root, String name) {
    var top = root.getAbsoluteFile();
    for (var at = top; at != null; at = at.getParentFile()) {
      if (new File(at, ".git").exists()) {
        top = at;
        break;
      }
    }
    for (var at = root.getAbsoluteFile(); at != null; at = at.getParentFile()) {
      var candidate = new File(at, name);
      if (candidate.isFile()) {
        return java.util.Optional.of(candidate);
      }
      if (at.equals(top)) {
        break;
      }
    }
    return java.util.Optional.empty();
  }
}
