package io.mutastic.maven;

import io.mutastic.api.BuildTool.PluginCommand;
import io.mutastic.api.BuildTool.PluginSetting;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/// How the Maven plugin spells a `mutastic` command and a setting: `mutastic run . :core
/// --threshold=70` is `mvn mutastic:run -Dmutastic.threshold=70 -pl core`, and the setting the
/// plugin's `<configuration>` element.
final class MavenPluginSpelling {
  private MavenPluginSpelling() {}

  /// What a list setting's items are called in a POM: `<reports><report>xml</report></reports>`.
  private static final Map<String, String> ITEMS =
      Map.of("testsFrom", "module", "reports", "report");

  /// The command's goal, `mutastic:run`, with its properties, the POM's directory and the module.
  static String command(PluginCommand command) {
    var words = new ArrayList<>(List.of("mvn", "mutastic:" + command.command()));
    if (!command.mutant().isEmpty()) {
      words.add("-Dmutastic.mutant=" + command.mutant());
    }
    command.properties().forEach(property -> words.add("-Dmutastic." + property));
    if (!command.directory().isEmpty()) {
      words.addAll(List.of("-f", command.directory()));
    }
    if (!command.module().isEmpty()) {
      words.addAll(List.of("-pl", command.module().substring(1)));
    }
    return String.join(" ", words);
  }

  /// The setting in the plugin's `<configuration>`.
  static String setting(PluginSetting setting) {
    var name = setting.name();
    var value = setting.flag().map(String::valueOf).orElse(setting.value());
    var element =
        setting.list()
            ? "<%s>\n    <%s>%s</%s>\n  </%s>"
                .formatted(name, ITEMS.get(name), value, ITEMS.get(name), name)
            : "<%s>%s</%s>".formatted(name, value, name);
    return "<configuration>\n  %s\n</configuration>".formatted(element);
  }
}
