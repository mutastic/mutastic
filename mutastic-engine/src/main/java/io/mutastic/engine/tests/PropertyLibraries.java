package io.mutastic.engine.tests;

import io.mutastic.api.Project;
import io.mutastic.api.PropertyTests;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import org.jspecify.annotations.Nullable;

/// The property-testing frameworks a test classpath holds, and what every test JVM of a run is
/// given so their inputs come from one seed: the [PropertyTests] a run reports, found here.
///
/// A property draws its inputs at random. Drawn afresh in each JVM, a mutant only some inputs catch
/// is caught in one run and missed in the next, and a property that fails for a rare input looks
/// like a flaky test. So where a framework takes its seed from outside the test, every test JVM of
/// a run, the coverage pass's and each mutant's, gets the same one, and every run the same one
/// unless the person sets it: caught then means caught, every time. A framework that can't be
/// seeded from outside is named, never guessed at.
///
/// - QuickTheories reads the system property `QT_SEED` for each theory, unless the test calls
///   `withFixedSeed`.
/// - Kotest's property tests read `kotest.proptest.default.seed`, unless a test's own
///   `PropTestConfig` names a seed.
/// - junit-quickcheck seeds a parameter only from its `@When(seed=…)`, in the source.
/// - proptastic reads `proptastic.seed` as each property starts, over the environment's
///   `PROPTASTIC_SEED`, unless the chain says `.seed(n)`: `0x` and hex digits only, as its failures
///   print seeds. It's found by its entry point's class on the test classpath, whatever its jar is
///   called, and its random stream is keyed on the test method's signature, never its class, so a
///   renamed copy of a test class draws what the class does.
/// - jqwik is only detected, never seeded or read from: its tests run as ordinary tests.
public final class PropertyLibraries {
  private PropertyLibraries() {}

  /// A Kotest setting that fails every property given a seed: a seed set for it would fail them
  /// all, so Kotest is left unseeded where it's on.
  static final String FAIL_IF_SEEDED = "kotest.proptest.seed.fail-if-set";

  /// Kotest's switch for saving a failing property's seed, to replay it in the next run: off, so a
  /// mutant's failure doesn't write to the person's home directory.
  static final String WRITE_FAILED = "kotest.proptest.seed.write-failed";

  /// What every test JVM gives proptastic besides its seed, so a run's inputs hang on the code and
  /// the seed alone, and it writes none of the person's files: no saved failures replayed first or
  /// saved (a mutant's failure would decide the runs after it), no events (a mutant's would
  /// overwrite the person's), no corpus, read or written (one that grew between two runs would make
  /// them draw differently with the code unchanged), and no colour, so its report reads as text
  /// whatever the person set. What it spends pinned, so nothing set for the person's own runs
  /// changes what a run draws (mutastic#455: on samples/proptastic, `nightly` caught one more
  /// mutant and took 17% longer): the profile `local`, and the tries, the time budget and the
  /// certainty empty, which proptastic reads as unset, so each test makes the tries it asks for,
  /// all of them, at the default certainty. No redraws, whose `fails for any:` fact mutastic never
  /// reads. Shrinking on, over a `false`, as a test can check what a failure shrank to (decision
  /// 31). As environment variables, the names proptastic's contract gives every setting in every
  /// language, over the test task's own.
  static final SequencedMap<String, String> PROPTASTIC_OFF = proptasticOff();

  private static SequencedMap<String, String> proptasticOff() {
    var off = new LinkedHashMap<String, String>();
    off.put("PROPTASTIC_REPLAY", "false");
    off.put("PROPTASTIC_EVENTS", "false");
    off.put("PROPTASTIC_CORPUS", "off");
    off.put("PROPTASTIC_COLOR", "never");
    off.put("PROPTASTIC_PROFILE", "local");
    off.put("PROPTASTIC_TRIES", "");
    off.put("PROPTASTIC_REDRAWS", "0");
    off.put("PROPTASTIC_SHRINK", "true");
    off.put("PROPTASTIC_BUDGET", "");
    off.put("PROPTASTIC_CERTAINTY", "");
    return Collections.unmodifiableSequencedMap(off);
  }

  /// The class proptastic is found by: its entry point, `forAll`'s.
  static final String PROPTASTIC_ENTRY = "io/proptastic/Proptastic.class";

  /// A property-testing framework a test classpath can hold, in the order they're named: by its
  /// name, as `run-started` gives it, and the system property it takes its seed from, if it takes
  /// one from outside.
  enum Framework {
    JUNIT_QUICKCHECK("junit-quickcheck", null),
    QUICKTHEORIES("quicktheories", "QT_SEED"),
    KOTEST("kotest", "kotest.proptest.default.seed"),
    PROPTASTIC("proptastic", "proptastic.seed"),
    JQWIK("jqwik", null);

    private final String said;
    private final @Nullable String seedProperty;

    Framework(String said, @Nullable String seedProperty) {
      this.said = said;
      this.seedProperty = seedProperty;
    }

    /// Whether `jar`, a test classpath entry, is one of this framework's: by its file name, for
    /// jqwik by its group's directory in a Gradle or Maven cache too, and for proptastic by its
    /// entry point's class, in a jar or a directory of classes.
    boolean holds(Path jar) {
      var name = jar.getFileName() == null ? "" : jar.getFileName().toString();
      return switch (this) {
        case JUNIT_QUICKCHECK -> name.startsWith("junit-quickcheck-");
        case QUICKTHEORIES -> name.startsWith("quicktheories-");
        case KOTEST -> name.startsWith("kotest-property");
        case PROPTASTIC -> holdsClass(jar, PROPTASTIC_ENTRY);
        case JQWIK -> name.startsWith("jqwik-") || jqwikGroup(jar);
      };
    }

    /// Whether a classpath entry, a jar or a directory, holds the class file `entry`: looked at
    /// once a run for each entry.
    private static boolean holdsClass(Path jar, String entry) {
      return LOOKED.computeIfAbsent(jar.toAbsolutePath().normalize(), path -> lookIn(path, entry));
    }

    private static boolean lookIn(Path path, String entry) {
      if (Files.isDirectory(path)) {
        return Files.isRegularFile(path.resolve(entry));
      }
      if (!Files.isRegularFile(path)) {
        return false;
      }
      try (var zip = new ZipFile(path.toFile())) {
        return zip.getEntry(entry) != null;
      } catch (IOException e) {
        return false;
      }
    }

    private static boolean jqwikGroup(Path jar) {
      var path = jar.toString().replace('\\', '/');
      return path.contains("/net.jqwik/") || path.contains("/net/jqwik/");
    }
  }

  /// Whether each classpath entry looked in holds proptastic's entry point.
  private static final Map<Path, Boolean> LOOKED = new ConcurrentHashMap<>();

  /// The property tests of `project`, when its tests use a framework: none otherwise.
  public static Optional<PropertyTests> of(Project project) {
    return of(project.dependencies(), project.jvmArgs());
  }

  /// The property tests of a test classpath, `dependencies`, run with `jvmArgs`: the person's seed
  /// is the first of the frameworks' seed properties they set there, as a whole number, or for
  /// proptastic as `0x` and hex digits. proptastic's `PROPTASTIC_SEED` isn't read: the system
  /// property every test JVM is given beats it.
  static Optional<PropertyTests> of(List<Path> dependencies, List<String> jvmArgs) {
    var used =
        Arrays.stream(Framework.values())
            .filter(framework -> dependencies.stream().anyMatch(framework::holds))
            .toList();
    if (used.isEmpty()) {
      return Optional.empty();
    }
    var seeded = used.stream().filter(framework -> takesASeed(framework, jvmArgs)).toList();
    var seed = seeded.isEmpty() ? Optional.<String>empty() : Optional.of(seed(seeded, jvmArgs));
    return Optional.of(
        new PropertyTests(
            names(used),
            seed,
            names(seeded),
            names(used.stream().filter(framework -> !seeded.contains(framework)).toList())));
  }

  /// Whether mutastic can give `framework` its seed: it takes one from outside, and for Kotest the
  /// person hasn't told it to fail a property given one.
  private static boolean takesASeed(Framework framework, List<String> jvmArgs) {
    if (framework.seedProperty == null) {
      return false;
    }
    return framework != Framework.KOTEST
        || !property(jvmArgs, FAIL_IF_SEEDED).orElse("").equals("true");
  }

  /// The person's seed, decimal, the first of `seeded`'s they set as that framework reads one; else
  /// [PropertyTests#SEED].
  private static String seed(List<Framework> seeded, List<String> jvmArgs) {
    return seeded.stream()
        .flatMap(framework -> personsSeed(framework, jvmArgs).stream())
        .findFirst()
        .orElse(PropertyTests.SEED);
  }

  /// The seed the person set for `framework`, decimal, if it's one the framework reads: a whole
  /// number, or for proptastic `0x` and hex digits.
  private static Optional<String> personsSeed(Framework framework, List<String> jvmArgs) {
    var set = property(jvmArgs, requireSeedProperty(framework));
    if (framework != Framework.PROPTASTIC) {
      return set.filter(WHOLE.asMatchPredicate());
    }
    return set.map(String::strip)
        .filter(HEX.asMatchPredicate())
        .map(hex -> new BigInteger(hex.substring(2), 16).toString());
  }

  private static final Pattern WHOLE = Pattern.compile("[0-9]+");

  /// A seed as proptastic reads it.
  private static final Pattern HEX = Pattern.compile("0[xX][0-9a-fA-F]{1,16}");

  /// The low 64 bits, as proptastic's seed has.
  private static final BigInteger LONG_BITS = BigInteger.ONE.shiftLeft(64).subtract(BigInteger.ONE);

  private static String requireSeedProperty(Framework framework) {
    return java.util.Objects.requireNonNull(framework.seedProperty, framework.said);
  }

  /// The value `jvmArgs` give the system property `key`, the last one, as the JVM takes it.
  private static Optional<String> property(List<String> jvmArgs, String key) {
    var flag = "-D" + key + "=";
    return jvmArgs.stream()
        .filter(arg -> arg.startsWith(flag))
        .map(arg -> arg.substring(flag.length()))
        .reduce((earlier, later) -> later);
  }

  private static List<String> names(List<Framework> frameworks) {
    return frameworks.stream().map(framework -> framework.said).toList();
  }

  /// What every test JVM of the run is given, after the project's own arguments, `theirs`, so it's
  /// the one seed: each seeded framework's seed property, Kotest's saved failures off, and any of
  /// proptastic's settings [#environment] gives that `theirs` set as a system property, set again
  /// as it gives them: Java's proptastic reads the system property before the variable.
  public static List<String> jvmArgs(PropertyTests properties, List<String> theirs) {
    var seeded = properties.seeded();
    var seed = properties.seed();
    var frameworks = properties.frameworks();
    var args = new ArrayList<String>();
    for (var framework : Framework.values()) {
      if (seeded.contains(framework.said) && seed.isPresent()) {
        args.add("-D" + requireSeedProperty(framework) + "=" + said(framework, seed.get()));
      }
    }
    if (frameworks.contains(Framework.KOTEST.said)) {
      args.add("-D" + WRITE_FAILED + "=false");
    }
    if (frameworks.contains(Framework.PROPTASTIC.said)) {
      PROPTASTIC_OFF.forEach(
          (variable, off) -> {
            var key = propertyOf(variable);
            if (property(theirs, key).isPresent()) {
              args.add("-D" + key + "=" + off);
            }
          });
    }
    return List.copyOf(args);
  }

  /// What every test JVM of the run has in its environment, over the test task's own: proptastic's
  /// saved failures, events, corpus and colour off, and what it spends pinned, when the tests use
  /// it.
  public static SequencedMap<String, String> environment(PropertyTests properties) {
    return properties.frameworks().contains(Framework.PROPTASTIC.said)
        ? PROPTASTIC_OFF
        : Collections.emptySortedMap();
  }

  /// The system property Java's proptastic reads for the setting `variable` names:
  /// `proptastic.events` for `PROPTASTIC_EVENTS`.
  private static String propertyOf(String variable) {
    return "proptastic."
        + variable.substring("PROPTASTIC_".length()).toLowerCase(java.util.Locale.ROOT);
  }

  /// The seed as `framework` reads it: proptastic only as `0x` and hex digits, as its failures
  /// print seeds (it refuses a bare number), of the low 64 bits; the others decimal.
  private static String said(Framework framework, String seed) {
    return framework == Framework.PROPTASTIC
        ? "0x" + new BigInteger(seed).and(LONG_BITS).toString(16)
        : seed;
  }
}
