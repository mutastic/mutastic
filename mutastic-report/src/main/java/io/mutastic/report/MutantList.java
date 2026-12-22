package io.mutastic.report;

import io.mutastic.api.Mutant;
import io.mutastic.api.Skip;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/// What `mutastic mutants` prints: each mutant on a line of its own, then how many there are. The
/// line is the Rust edition's, `m855c8e3c src/main/java/com/example/pricing/Pricing.java:17:15
/// mutastic/boundary >= becomes > in Pricing.discount()`: the id, the change's place to the column,
/// the operator, the change in the words a card uses, and the method as the source names it.
///
/// The lines go by where the change is in the source: by file, then line, then column, as both
/// editions list them. Mutants at one place keep the order they were found in.
///
/// A mutant a run skips as generated isn't listed, nor counted: a tool wrote its code (a
/// framework's `$Bean$Definition`, marked `@Generated` in its class file), so no test is meant to
/// pin it, and a count with it in sizes nothing a run does.
public final class MutantList {
  /// How a skipped mutant's reason starts when a tool wrote its code, as [Skip] says it.
  private static final String GENERATED =
      Skip.Kind.GENERATED.name().toLowerCase(Locale.ROOT) + ": ";

  private final SourceView sources;

  /// Lists mutants with their files, places and changes as `sources` finds them.
  public MutantList(SourceView sources) {
    this.sources = sources;
  }

  /// Each listed mutant's line, by its place in the source, then `11 mutants`.
  public String of(List<Mutant> mutants) {
    return of(mutants, List.of());
  }

  /// Each listed mutant's line, by its place in the source, then each of `notes`, then `11
  /// mutants`: the count stays last, and each mutant's line its own, whatever is said about them.
  public String of(List<Mutant> mutants, List<String> notes) {
    var listed =
        mutants.stream()
            .filter(MutantList::listed)
            .map(mutant -> new Placed(mutant, sources.file(mutant), sources.place(mutant)))
            .sorted(BY_PLACE)
            .toList();
    var text = new StringBuilder();
    listed.forEach(placed -> text.append(line(placed)).append('\n'));
    notes.forEach(note -> text.append(note).append('\n'));
    return text.append(listed.size()).append(" mutants\n").toString();
  }

  /// A mutant with its file and its place in it, as its line shows them.
  private record Placed(Mutant mutant, String file, SourceView.Place place) {}

  /// By file, then line, then column; a stable sort keeps mutants at one place as found.
  private static final Comparator<Placed> BY_PLACE =
      Comparator.comparing(Placed::file)
          .thenComparingInt(placed -> placed.place().line())
          .thenComparingInt(placed -> placed.place().start());

  /// Whether the mutant is listed: not when a run skips it as generated.
  static boolean listed(Mutant mutant) {
    return mutant.skipped().filter(reason -> reason.startsWith(GENERATED)).isEmpty();
  }

  /// One mutant's line.
  public String line(Mutant mutant) {
    return line(new Placed(mutant, sources.file(mutant), sources.place(mutant)));
  }

  private String line(Placed placed) {
    var mutant = placed.mutant();
    var change = sources.advice(mutant).change().replace("`", "");
    return "%s %s:%d:%d %s %s in %s"
        .formatted(
            mutant.id(),
            placed.file(),
            placed.place().line(),
            placed.place().start(),
            mutant.operator().id(),
            change,
            HumanText.methodLabel(mutant));
  }
}
