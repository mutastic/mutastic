package io.mutastic.worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ProbesTest {
  private static final com.sun.management.ThreadMXBean THREADS =
      (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

  @BeforeEach
  @AfterEach
  void clear() {
    Probes.reset();
  }

  @Test
  void recordsEachValueOnceUpToTheCap() {
    Probes.startTest("first");
    Probes.value(3, 20_435);
    Probes.value(3, 20_435);
    Probes.value(3, -7);
    for (int i = 0; i < 100; i++) {
      Probes.value(4, i);
    }
    Probes.startTest("second");
    Probes.value(3, 1);
    Probes.flush();

    var first = Probes.valuesByTest().get("first");
    assertThat(first.get(3)).containsExactlyInAnyOrder(20_435L, -7L);
    assertThat(first.get(4)).hasSize(Probes.VALUES_PER_PARAMETER);
    assertThat(Probes.valuesByTest().get("second").get(3)).containsExactly(1L);
  }

  @Test
  void aParameterIdPastTheFirstRowsIsKept() {
    Probes.startTest("wide");
    Probes.value(5_000, 9);
    Probes.flush();

    assertThat(Probes.valuesByTest().get("wide").get(5_000)).containsExactly(9L);
  }

  /// A test that measures what the code under it allocates must see the same under coverage: the
  /// probes ran on every call, and boxing a repeated value cost a `Long` each time.
  @Test
  void recordingAllocatesNothingOnceTheRowExists() {
    Probes.startTest("hot");
    Probes.value(300, 20_435);
    Probes.value(301, 0);
    Probes.line(2);

    long before = THREADS.getCurrentThreadAllocatedBytes();
    for (int i = 0; i < 100_000; i++) {
      Probes.value(300, 20_435);
      Probes.value(301, i % 1_000);
      Probes.line(2);
    }
    long allocated = THREADS.getCurrentThreadAllocatedBytes() - before;

    assertThat(allocated).isLessThan(1_024);
  }
}
