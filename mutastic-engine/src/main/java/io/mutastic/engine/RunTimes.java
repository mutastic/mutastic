package io.mutastic.engine;

import io.mutastic.api.Report;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/// How long the last full run took, and each of its tests, kept in `run-times.tsv` beside
/// `last-run.tsv`, so `mutastic doctor` can say which tests are slow, and whether a full run is too
/// long to wait for (decision 88).
///
/// The file is one entry per line, tab-separated: `operators` and `code`, as the run's record has
/// them, `took <ms>`, then `test <ms> <name>` for each test. Its times are of the run on record
/// only when both are the record's: a mutastic from before it was kept writes the record and leaves
/// this file as it was.
///
/// @param operators the ids of the operators the run used, as its record has them
/// @param code the hash of the code and tests it ran, as its record has it
/// @param took how long all of it took
/// @param tests each test, with how long it takes with no mutant in
public record RunTimes(String operators, String code, Duration took, Map<String, Duration> tests) {
  /// The file's name, in a work directory.
  public static final String FILE = "run-times.tsv";

  /// Copies `tests`, so a map changed later doesn't change the times.
  public RunTimes {
    tests = Map.copyOf(tests);
  }

  /// Keeps `report`'s times in `work`, beside its `record`. Where no test ran here, as for a run
  /// put together from shares, there's nothing to keep, and none are left of a run before it.
  public static void keep(Path work, RunRecord record, Report report) {
    var file = work.resolve(FILE);
    try {
      if (report.testTimes().isEmpty()) {
        Files.deleteIfExists(file);
        return;
      }
      var times =
          new RunTimes(record.operators(), record.code(), report.took(), report.testTimes());
      Files.write(file, times.lines());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private List<String> lines() {
    var lines =
        new ArrayList<>(
            List.of("operators\t" + operators, "code\t" + code, "took\t" + took.toMillis()));
    new TreeMap<>(tests)
        .forEach((test, time) ->
            lines.add("test\t%d\t%s".formatted(time.toMillis(), OneLine.escaped(test))));
    return lines;
  }

  /// The times kept in `work` of the run `record` is of: empty when there are none, they can't be
  /// read, or they're another run's.
  public static Optional<RunTimes> read(Path work, RunRecord record) {
    var file = work.resolve(FILE);
    if (!Files.isRegularFile(file)) {
      return Optional.empty();
    }
    try {
      return Optional.of(parsed(Files.readAllLines(file)))
          .filter(times -> times.operators().equals(record.operators()))
          .filter(times -> times.code().equals(record.code()));
    } catch (IOException | RuntimeException e) {
      return Optional.empty(); // unreadable times are no times: the next run writes new ones
    }
  }

  private static RunTimes parsed(List<String> lines) {
    var fields = new LinkedHashMap<String, String>();
    var tests = new LinkedHashMap<String, Duration>();
    for (var line : lines) {
      var parts = line.split("\t", -1);
      if (parts[0].equals("test")) {
        tests.put(OneLine.unescaped(parts[2]), millis(parts[1]));
      } else {
        fields.put(parts[0], parts[1]);
      }
    }
    return new RunTimes(
        required(fields, "operators"),
        required(fields, "code"),
        millis(required(fields, "took")),
        tests);
  }

  private static Duration millis(String text) {
    return Duration.ofMillis(Long.parseLong(text));
  }

  private static String required(Map<String, String> fields, String name) {
    return Optional.ofNullable(fields.get(name))
        .orElseThrow(() -> new IllegalArgumentException("no " + name));
  }
}
