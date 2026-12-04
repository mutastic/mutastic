package io.mutastic.worker;

import static org.assertj.core.api.Assertions.assertThat;

import io.mutastic.worker.fixture.Rot13Provider;
import io.mutastic.worker.fixture.SumProvider;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.Provider;
import java.security.Security;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/// The JVM's security providers, cleared of the project's for a run in a fresh loader, and put back
/// after it.
class SecurityProvidersTest {
  private static final String SUM = "MutasticSum";

  @AfterEach
  void leaveTheJvmAsItWas() {
    Security.removeProvider(SUM);
    Security.removeProvider("MutasticRot13");
  }

  /// `Security.addProvider` ignores a name already there: a fresh loader's test registered its own,
  /// and got the worker's loader's, never its mutant.
  @Test
  void aFreshRunGetsTheProviderItRegisters() throws Exception {
    Security.addProvider(projects());

    var providers = SecurityProviders.withoutTheProject();
    var fresh = projects();
    Security.addProvider(fresh);

    assertThat(MessageDigest.getInstance("Sum", SUM).getProvider()).isSameAs(fresh);
    providers.putBack();
  }

  /// The worker's loader's tests run on after it, and a fresh loader's provider would hand them
  /// that loader's classes, with its mutant in.
  @Test
  void afterItTheProvidersAreAsTheyWere() throws Exception {
    var workers = projects();
    Security.insertProviderAt(workers, 1);
    var before = List.of(Security.getProviders());

    var providers = SecurityProviders.withoutTheProject();
    Security.addProvider(projects());
    providers.putBack();

    assertThat(Security.getProviders()).containsExactlyElementsOf(before);
    assertThat(Security.getProviders()[0]).isSameAs(workers);
  }

  /// As the workaround does: the run removes the worker's loader's provider and adds its own.
  @Test
  void aProviderTheRunRemovedComesBackInItsPlace() throws Exception {
    var workers = projects();
    Security.insertProviderAt(workers, 2);
    var before = List.of(Security.getProviders());

    var providers = SecurityProviders.withoutTheProject();
    Security.removeProvider(SUM);
    Security.insertProviderAt(projects(), 1);
    providers.putBack();

    assertThat(Security.getProviders()).containsExactlyElementsOf(before);
  }

  /// A library's provider holds none of the project's classes: the run keeps it.
  @Test
  void aLibrarysProviderStays() {
    var library = new Rot13Provider();
    Security.addProvider(library);

    var providers = SecurityProviders.withoutTheProject();

    assertThat(Security.getProvider("MutasticRot13")).isSameAs(library);
    providers.putBack();
  }

  /// The provider, defined anew by a loader of the worker's, as a fresh loader defines it.
  private static Provider projects() throws Exception {
    var loader =
        new ProductionLoader(
            roots(),
            Map.of(),
            List.of(),
            new TestSplit(Set.of(), Set.of()),
            ClassLoader.getPlatformClassLoader());
    return Class.forName(SumProvider.class.getName(), true, loader)
        .asSubclass(Provider.class)
        .getConstructor()
        .newInstance();
  }

  private static List<Path> roots() throws Exception {
    return List.of(
        Path.of(SumProvider.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
  }
}
