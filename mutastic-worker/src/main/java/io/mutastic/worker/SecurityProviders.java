package io.mutastic.worker;

import java.security.Provider;
import java.security.Security;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/// The JVM's security providers (`java.security.Security`), cleared of the project's for a run in a
/// fresh loader, and put back as they were after it.
///
/// The list is the JVM's, not a loader's, so a provider a test registered in the worker's loader
/// outlasts that loader's run, and a run with every class loaded anew still finds it. And
/// `Security.addProvider` ignores a provider whose name is already there, so a test that registers
/// its own provider and asks for its algorithm by name (`KEM.getInstance("Kyber", "BCPQC.KEM")`)
/// got the worker's loader's copy, never the fresh loader's mutant, and every catch run again in a
/// fresh loader looked stale. Cleared, the run registers its own, as one run of the build would;
/// put back, it leaves none of its loader's behind for the worker's loader's next run, which would
/// get that loader's classes with its mutant in.
///
/// Only the fresh loader's runs: in the worker's loader each mutant is redefined in place, so the
/// class a provider registered there makes is the mutant, and a provider a production class's
/// static initialiser registered would never be registered again.
final class SecurityProviders {
  /// For mutastic's own tests: keep the project's providers in a fresh run, as before this class,
  /// so a registry kept for the whole JVM holds the worker's loader's class and a mutant's tests
  /// pass without meeting it, which a run must call not reached (decision 71). A build's test JVM
  /// arguments set it: `-Dmutastic.keepProviders=true`.
  static final String KEEP = "mutastic.keepProviders";

  private final Provider[] before;

  private SecurityProviders(Provider[] before) {
    this.before = before.clone();
  }

  /// Removes every provider whose class a loader of the worker's, the project's, defined;
  /// [#putBack] puts the list back as it was now.
  static SecurityProviders withoutTheProject() {
    var providers = Security.getProviders();
    if (Boolean.getBoolean(KEEP)) {
      return new SecurityProviders(providers);
    }
    for (var provider : providers) {
      if (isTheProjects(provider)) {
        Security.removeProvider(provider.getName());
      }
    }
    return new SecurityProviders(providers);
  }

  /// Whether a loader of the worker's, one of the project's classes, defined `provider`'s class.
  static boolean isTheProjects(Provider provider) {
    return provider.getClass().getClassLoader() instanceof RootsLoader;
  }

  /// The providers in the order they were, without any the run added.
  void putBack() {
    var held = identities(before);
    for (var provider : Security.getProviders()) {
      if (!held.contains(provider)) {
        Security.removeProvider(provider.getName());
      }
    }
    var now = identities(Security.getProviders());
    for (int at = 0; at < before.length; at++) {
      if (!now.contains(before[at])) {
        Security.insertProviderAt(before[at], at + 1);
      }
    }
  }

  /// The providers themselves: two of one class, name and services are equal, and only the one
  /// registered is the one a run's loader made.
  private static Set<Provider> identities(Provider[] providers) {
    Set<Provider> identities = Collections.newSetFromMap(new IdentityHashMap<>());
    identities.addAll(Arrays.asList(providers));
    return identities;
  }
}
