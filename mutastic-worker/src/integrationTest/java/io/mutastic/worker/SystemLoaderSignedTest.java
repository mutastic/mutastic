package io.mutastic.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.mutastic.worker.fixture.CounterTest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// The worker's system class loader, run here directly: the JVM makes it before any agent starts,
/// so the coverage agent never sees it run in a worker.
///
/// The integration tests, which sign a jar with `keytool` and `jarsigner`; [SystemLoaderTest] has
/// the rest.
class SystemLoaderSignedTest {

  @TempDir Path temp;

  /// A signed provider jar, as a JCE provider is shipped: its classes carry its signer, as the
  /// JDK's class path gives them, and the provider it registers hands out its cipher.
  @Test
  void aSignedProvidersClassesCarryItsSignerAndItsCipherWorks() throws Exception {
    var jar = signed(jarOf(temp.resolve("provider.jar"), PROVIDER, PROVIDER + "$Rot13"));
    var system = new SystemLoader(ClassLoader.getPlatformClassLoader(), jar.toString());

    var providerClass = system.loadClass(PROVIDER);
    assertThat(providerClass.getProtectionDomain().getCodeSource().getCodeSigners())
        .singleElement()
        .satisfies(
            signer ->
                assertThat(signer.getSignerCertPath().getCertificates().get(0).toString())
                    .contains("CN=mutastic test signer"));

    var provider = (java.security.Provider) providerClass.getConstructor().newInstance();
    var cipher = javax.crypto.Cipher.getInstance("Rot13", provider);
    cipher.init(
        javax.crypto.Cipher.ENCRYPT_MODE,
        new javax.crypto.spec.SecretKeySpec(new byte[1], "Rot13"));
    assertThat(cipher.doFinal(new byte[] {1, 2})).containsExactly(14, 15);
  }

  /// A signed jar whose class no longer matches its signature is refused outright, as the JDK's
  /// class path refuses it: never defined as if it were unsigned.
  @Test
  void aSignedClassThatDoesntMatchItsSignatureIsRefused() throws Exception {
    var jar = signed(jarOf(temp.resolve("provider.jar"), PROVIDER, PROVIDER + "$Rot13"));
    var tampered = temp.resolve("tampered.jar");
    try (var in = new java.util.jar.JarFile(jar.toFile());
        var out = new JarOutputStream(Files.newOutputStream(tampered))) {
      for (var entry : Collections.list(in.entries())) {
        var bytes = in.getInputStream(entry).readAllBytes();
        if (entry.getName().equals(PROVIDER.replace('.', '/') + ".class")) {
          bytes[bytes.length - 1] ^= 1;
        }
        out.putNextEntry(new JarEntry(entry.getName()));
        out.write(bytes);
      }
    }
    var system = new SystemLoader(ClassLoader.getPlatformClassLoader(), tampered.toString());

    assertThatThrownBy(() -> system.loadClass(PROVIDER))
        .isInstanceOf(SecurityException.class)
        .hasMessageContaining("digest");
  }

  private static final String PROVIDER = "io.mutastic.worker.fixture.Rot13Provider";

  /// A jar of these classes, from the test classes.
  private static Path jarOf(Path jar, String... classes) throws Exception {
    try (var out = new JarOutputStream(Files.newOutputStream(jar))) {
      for (var name : classes) {
        var entry = name.replace('.', '/') + ".class";
        out.putNextEntry(new JarEntry(entry));
        out.write(Files.readAllBytes(roots().get(0).resolve(entry)));
      }
    }
    return jar;
  }

  /// `jar`, signed in place with a key made for it, by the JDK's own tools.
  private Path signed(Path jar) throws Exception {
    var bin = Path.of(System.getProperty("java.home"), "bin");
    var keystore = temp.resolve("signer.p12").toString();
    run(
        bin.resolve("keytool").toString(),
        "-genkeypair",
        "-keystore",
        keystore,
        "-storepass",
        "changeit",
        "-alias",
        "signer",
        "-keyalg",
        "RSA",
        "-dname",
        "CN=mutastic test signer",
        "-validity",
        "2");
    run(
        bin.resolve("jarsigner").toString(),
        "-keystore",
        keystore,
        "-storepass",
        "changeit",
        jar.toString(),
        "signer");
    return jar;
  }

  private static void run(String... command) throws Exception {
    var process = new ProcessBuilder(command).redirectErrorStream(true).start();
    var output =
        new String(
            process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
    assertThat(process.waitFor()).as(output).isZero();
  }

  private static List<Path> roots() throws Exception {
    return List.of(
        Path.of(CounterTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()));
  }
}
