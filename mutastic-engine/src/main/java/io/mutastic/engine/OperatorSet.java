package io.mutastic.engine;

import io.mutastic.api.BuiltIn;
import io.mutastic.api.Nearest;
import io.mutastic.api.Operator;
import io.mutastic.api.Operator.Tier;
import io.mutastic.api.Policy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/// Which operators a run uses: every operator there is (mutastic's own, its stream rules, and what
/// the project's plugins and rules files add), narrowed to what `--operators` or `operators:`
/// chooses.
///
/// A choice is a list of words, each one of:
///
/// - a set: `defaults` (what runs unless told otherwise); `stronger` (those and the stronger ones);
///   `extended` (the operators on modern APIs alone, so it's added to another set:
///   `defaults,extended`); or `all` (every operator, in every tier);
/// - an operator's id, `mutastic/arithmetic-replacement`;
/// - a namespace, every operator whose id starts with it, `stream`;
///
/// with a `-` in front to leave it out: `defaults,-stream`. A list that only leaves things out
/// starts from `defaults`.
public final class OperatorSet {
  private static final List<String> SETS = List.of("defaults", "stronger", "extended", "all");

  private OperatorSet() {}

  /// Every operator there is for this project, in a fixed order: mutastic's own, then its rules,
  /// then its operators written as code, then the project's.
  public static List<Operator> available(List<? extends Operator> added) {
    var all = new ArrayList<Operator>(Arrays.asList(BuiltIn.values()));
    all.addAll(CallRules.BUILT_IN);
    all.add(ReverseOrdering.INSTANCE);
    all.addAll(added);
    return List.copyOf(all);
  }

  /// A word in a choice of operators that names no set, operator or namespace.
  public static final class Unknown extends IllegalArgumentException {
    @java.io.Serial private static final long serialVersionUID = 1L;

    private final String name;
    private final transient List<String> known;

    Unknown(String name, List<String> known, List<String> namespaces) {
      super(said(name, known, namespaces));
      this.name = name;
      this.known = known;
    }

    /// As the Rust edition says it: the close one, if there's one; then what a word may name, and
    /// the command that lists every operator's id.
    private static String said(String name, List<String> known, List<String> namespaces) {
      return headline(name, known)
          + "\nIt takes a set (%s), a namespace (%s) or an operator's id. To see each id:\n"
              .formatted(listed(SETS), listed(namespaces))
          + "  mutastic mutants --operators=all";
    }

    private static String headline(String name, List<String> known) {
      return name
          + " isn't an operator mutastic has."
          + Nearest.name(name, known).map(" There's one called %s."::formatted).orElse("");
    }

    /// `a, b or c`.
    private static String listed(List<String> names) {
      return names.size() < 2
          ? String.join("", names)
          : String.join(", ", names.subList(0, names.size() - 1)) + " or " + names.getLast();
    }

    /// The message's first line: the word isn't an operator, and the close one, if there's one.
    public String headline() {
      return headline(name, known);
    }

    /// The word, without a `-` in front.
    public String name() {
      return name;
    }

    /// The set, operator or namespace close to it, if there's one.
    public java.util.Optional<String> closest() {
      return Nearest.name(name, known);
    }
  }

  /// The operators the policy chooses.
  ///
  /// @throws Unknown for a word that names nothing, saying what there is
  public static List<Operator> active(Policy policy) {
    var all = available(added(policy));
    var words = policy.operators().isEmpty() ? List.of("defaults") : policy.operators();
    var chosen = new LinkedHashSet<Operator>();
    if (words.stream().allMatch(word -> word.startsWith("-"))) {
      chosen.addAll(named("defaults", all));
    }
    for (String word : words) {
      boolean without = word.startsWith("-");
      var name = without ? word.substring(1) : word;
      var named = named(name, all);
      if (named.isEmpty()) {
        throw new Unknown(name, List.copyOf(known(all)), namespaces(all));
      }
      if (without) {
        named.forEach(chosen::remove);
      } else {
        chosen.addAll(named);
      }
    }
    return all.stream().filter(chosen::contains).toList();
  }

  private static List<Operator> added(Policy policy) {
    var added = new ArrayList<Operator>(policy.mutators());
    added.addAll(policy.classMutators());
    return added;
  }

  private static List<Operator> named(String name, List<Operator> all) {
    return switch (name) {
      case "defaults" -> inTiers(all, Tier.DEFAULTS);
      case "stronger" -> inTiers(all, Tier.DEFAULTS, Tier.STRONGER);
      case "extended" -> inTiers(all, Tier.EXTENDED);
      case "all" -> all;
      default ->
          all.stream()
              .filter(op -> op.id().equals(name) || op.id().startsWith(name + "/"))
              .toList();
    };
  }

  private static List<Operator> inTiers(List<Operator> all, Tier... tiers) {
    var chosen = Set.of(tiers);
    return all.stream().filter(op -> chosen.contains(op.tier())).toList();
  }

  /// The namespaces of the operators, in order: `mutastic`, `stream`.
  private static List<String> namespaces(List<Operator> all) {
    return List.copyOf(
        all.stream()
            .map(op -> op.id().substring(0, op.id().indexOf('/')))
            .collect(java.util.stream.Collectors.toCollection(TreeSet::new)));
  }

  /// The sets, the namespaces and every operator's id.
  private static Set<String> known(List<Operator> all) {
    var names = new LinkedHashSet<>(SETS);
    var rest = new TreeSet<String>();
    for (Operator op : all) {
      rest.add(op.id().substring(0, op.id().indexOf('/')));
      rest.add(op.id());
    }
    names.addAll(rest);
    return names;
  }
}
