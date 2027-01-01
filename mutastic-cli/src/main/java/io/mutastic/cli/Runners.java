package io.mutastic.cli;

import io.mutastic.api.BuildTool;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/// A `mutastic` command as each build plugin runs it, for the docs, as each [BuildTool] spells it:
/// `mutastic run . :core --threshold=70` is `./gradlew :core:mutasticRun -Pmutastic.threshold=70`
/// and `mvn mutastic:run -Dmutastic.threshold=70 -pl core`. Each option becomes its `mutastic.`
/// property, read from [Options], so the forms can't name a property the plugins don't pass on.
final class Runners {
  private Runners() {}

  /// `mutastic run --threshold=70`, read: its command, the options with their values, the mutant's
  /// id, or several by commas as a property takes them, the directory and the module.
  private record Read(
      String command, List<Setting> settings, String id, String directory, String module) {}

  /// One option as given, and its value: empty for a flag or a bare `--since`.
  record Setting(Option option, String value) {
    /// `threshold=70`, `confirmCatches`, `suggestions=false`: as a plugin property, after
    /// `mutastic.`.
    String property() {
      var name = option.property();
      if (option.negated()) {
        return name + "=false";
      }
      return option.kind() == Option.Kind.FLAG ? name : name + "=" + value;
    }
  }

  /// Whether a build plugin runs it: not `gate`, which an agent's hooks call as the command, nor
  /// `next`, `baseline` and `mutants`, which the plugins have no goal or task for yet, nor `init`
  /// and `doctor`, which run no build.
  static boolean byThePlugins(String commandLine) {
    return !commandLine.startsWith("mutastic gate ")
        && Main.Subcommand.in(commandLine).filter(NOT_BY_THE_PLUGINS::contains).isEmpty();
  }

  private static final java.util.Set<Main.Subcommand> NOT_BY_THE_PLUGINS =
      java.util.EnumSet.of(
          Main.Subcommand.NEXT,
          Main.Subcommand.BASELINE,
          Main.Subcommand.MUTANTS,
          Main.Subcommand.INIT,
          Main.Subcommand.DOCTOR);

  /// Empty for a command the plugins don't run.
  static String gradle(String commandLine) {
    return spelled("Gradle", commandLine);
  }

  /// Empty for a command the plugins don't run.
  static String maven(String commandLine) {
    return spelled("Maven", commandLine);
  }

  /// The command as the build tool named `tool`'s plugin runs it: empty for a command the plugins
  /// don't run.
  private static String spelled(String tool, String commandLine) {
    if (!byThePlugins(commandLine)) {
      return "";
    }
    var read = read(commandLine);
    var command =
        new BuildTool.PluginCommand(
            read.command,
            read.module,
            read.directory,
            read.id,
            read.settings.stream().map(Setting::property).toList());
    return BuildTools.named(tool).flatMap(found -> found.pluginCommand(command)).orElse("");
  }

  /// The option's setting in `build.gradle.kts`, as its example sets it: `mutastic { threshold = 70
  /// }`. Empty when it isn't a build-file setting.
  static String gradleBuild(Option option) {
    return built("Gradle", option);
  }

  /// The option's setting in the plugin's `<configuration>`, as its example sets it. Empty when it
  /// isn't a build-file setting.
  static String mavenBuild(Option option) {
    return built("Maven", option);
  }

  private static String built(String tool, Option option) {
    var setting = setting(option);
    if (setting == null) {
      return "";
    }
    var asked =
        new BuildTool.PluginSetting(
            option.property(),
            setting.value(),
            option.kind() == Option.Kind.REPEATED,
            option.kind() == Option.Kind.FLAG
                ? java.util.Optional.of(!option.negated())
                : java.util.Optional.empty());
    return BuildTools.named(tool).flatMap(found -> found.pluginSetting(asked)).orElse("");
  }

  /// The setting the option's example gives it, or null when the plugins take it on the command
  /// line only.
  private static @Nullable Setting setting(Option option) {
    if (!option.buildSetting()) {
      return null;
    }
    return read(option.example()).settings.stream()
        .filter(setting -> setting.option().equals(option))
        .findFirst()
        .orElse(null);
  }

  private static Read read(String commandLine) {
    var words = words(commandLine);
    var command = words.get(1);
    var settings = new ArrayList<Setting>();
    var ids = new ArrayList<String>();
    var directory = "";
    var module = "";
    boolean takesId = Main.Subcommand.of(command).map(each -> each.takesMutantId).orElse(false);
    for (String word : words.subList(2, words.size())) {
      if (word.startsWith("--")) {
        int equals = word.indexOf('=');
        var option = Options.named(equals < 0 ? word : word.substring(0, equals));
        settings.add(new Setting(option, equals < 0 ? "" : word.substring(equals + 1)));
      } else if (word.startsWith(":")) {
        module = word;
      } else if (takesId && word.matches("m[0-9a-f]{8}")) {
        ids.add(word);
      } else if (!word.equals(".")) {
        directory = word;
      }
    }
    return new Read(command, settings, String.join(",", ids), directory, module);
  }

  /// `line` split as a shell would: on spaces, but not inside double quotes, which stay.
  private static List<String> words(String line) {
    var words = new ArrayList<String>();
    var word = new StringBuilder();
    boolean quoted = false;
    for (int index = 0; index < line.length(); index++) {
      char character = line.charAt(index);
      if (character == '"') {
        quoted = !quoted;
      }
      if (character == ' ' && !quoted) {
        if (word.length() > 0) {
          words.add(word.toString());
          word.setLength(0);
        }
      } else {
        word.append(character);
      }
    }
    if (word.length() > 0) {
      words.add(word.toString());
    }
    return words;
  }
}
