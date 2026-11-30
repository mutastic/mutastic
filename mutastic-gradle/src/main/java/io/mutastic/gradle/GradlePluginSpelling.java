package io.mutastic.gradle;

import io.mutastic.api.BuildTool.PluginCommand;
import io.mutastic.api.BuildTool.PluginSetting;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/// How the Gradle plugin spells a `mutastic` command and a setting: `mutastic run . :core
/// --threshold=70` is `./gradlew :core:mutasticRun -Pmutastic.threshold=70`, and the setting
/// `mutastic { threshold = 70 }` in `build.gradle.kts`.
final class GradlePluginSpelling {
  private GradlePluginSpelling() {}

  /// The command's task, `mutasticRun`, with its properties and the project directory.
  static String command(PluginCommand command) {
    var name = command.command();
    var task = "mutastic" + name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    var module = command.module();
    var words =
        new ArrayList<>(List.of("./gradlew", module + (module.isEmpty() ? "" : ":") + task));
    if (!command.mutant().isEmpty()) {
      words.add("-Pmutastic.mutant=" + command.mutant());
    }
    command.properties().forEach(property -> words.add("-Pmutastic." + property));
    if (!command.directory().isEmpty()) {
      words.addAll(List.of("-p", command.directory()));
    }
    return String.join(" ", words);
  }

  /// The setting in the `mutastic` block of `build.gradle.kts`.
  static String setting(PluginSetting setting) {
    var value =
        setting.list()
            ? "listOf(\"" + setting.value() + "\")"
            : setting
                .flag()
                .map(String::valueOf)
                .orElseGet(
                    () ->
                        setting.value().matches("-?\\d+")
                            ? setting.value()
                            : "\"" + setting.value() + "\"");
    return "mutastic {\n    %s = %s\n}".formatted(setting.name(), value);
  }
}
