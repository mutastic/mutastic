package io.mutastic.report;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/// What `mutation.json` says of the run that wrote it, read back: when it started, the threshold it
/// was held to, and how each file's mutants fared. The report says which file a mutant is in, which
/// a run record doesn't.
///
/// @param startedAt when the run started: empty in a report from before it was written
/// @param files each source file, by its path from the project, in the report's order
/// @param untested each function with code no test reaches, the most of it first, then by file and
///   line; none from a report that doesn't say which function a mutant is in
public record ReportedRun(
    Optional<Instant> startedAt, int threshold, List<SourceFile> files, List<Untested> untested) {
  /// A source file's mutants, counted as the score counts them: one skipped is in none.
  ///
  /// @param mutants every mutant in it, skipped ones too
  /// @param caught those a test caught, a timeout among them
  /// @param missed those its tests ran and didn't catch
  /// @param notCovered those no test reaches
  public record SourceFile(String path, int mutants, int caught, int missed, int notCovered) {}

  /// A function with code no test reaches.
  ///
  /// @param name as a card names it, `CsvImport.item()`
  /// @param path its file, from the project
  /// @param line its first line no test reaches
  /// @param mutants how many of its mutants no test reaches
  public record Untested(String name, String path, int line, int mutants) {}

  /// Copies `files` and `untested`.
  public ReportedRun {
    files = List.copyOf(files);
    untested = List.copyOf(untested);
  }

  /// How many mutants the report holds.
  public int mutants() {
    return files.stream().mapToInt(SourceFile::mutants).sum();
  }

  /// The run the report `json` is of: empty when there's no such file, or it isn't a report.
  public static Optional<ReportedRun> read(Path json) {
    try {
      return JsonReader.read(Files.readString(json)) instanceof Map<?, ?> document
              && document.get("files") instanceof Map
          ? Optional.of(of(document))
          : Optional.empty();
    } catch (IOException | IllegalArgumentException | DateTimeException e) {
      return Optional.empty(); // none, cut short, or another tool's
    }
  }

  private static ReportedRun of(Map<?, ?> document) {
    var facts = object(document.get("mutastic"));
    var files = new ArrayList<SourceFile>();
    var untested = new ArrayList<Untested>();
    object(document.get("files"))
        .forEach((path, file) -> {
          files.add(counted(String.valueOf(path), object(file)));
          untested.addAll(untested(String.valueOf(path), object(file)));
        });
    untested.sort(
        Comparator.comparingInt(Untested::mutants)
            .reversed()
            .thenComparing(Untested::path)
            .thenComparingInt(Untested::line));
    return new ReportedRun(
        facts.get("startedAt") instanceof String at
            ? Optional.of(Instant.parse(at))
            : Optional.empty(),
        facts.get("threshold") instanceof Number threshold ? threshold.intValue() : 0,
        files,
        untested);
  }

  /// The functions of a file with code no test reaches.
  private static Collection<Untested> untested(String path, Map<?, ?> file) {
    var functions = new LinkedHashMap<String, Untested>();
    for (Object listed : mutants(file)) {
      var mutant = object(listed);
      var start = object(object(mutant.get("location")).get("start"));
      if ("NoCoverage".equals(mutant.get("status"))
          && object(mutant.get("mutastic")).get("method") instanceof String name
          && start.get("line") instanceof Number line) {
        functions.merge(
            name,
            new Untested(name, path, line.intValue(), 1),
            (one, other) ->
                new Untested(
                    name,
                    path,
                    Math.min(one.line(), other.line()),
                    one.mutants() + other.mutants()));
      }
    }
    return functions.values();
  }

  private static List<?> mutants(Map<?, ?> file) {
    return file.get("mutants") instanceof List<?> listed ? listed : List.of();
  }

  private static SourceFile counted(String path, Map<?, ?> file) {
    int mutants = 0;
    int caught = 0;
    int missed = 0;
    int notCovered = 0;
    for (Object mutant : mutants(file)) {
      mutants++;
      switch (String.valueOf(object(mutant).get("status"))) {
        case "Killed", "Timeout" -> caught++;
        case "Survived" -> missed++;
        case "NoCoverage" -> notCovered++;
        default -> {
          // ignored, or reached by no test that could catch it: not in the score
        }
      }
    }
    return new SourceFile(path, mutants, caught, missed, notCovered);
  }

  /// `value` as an object; empty when it isn't one.
  private static Map<?, ?> object(@org.jspecify.annotations.Nullable Object value) {
    return value instanceof Map<?, ?> map ? map : Map.of();
  }
}
