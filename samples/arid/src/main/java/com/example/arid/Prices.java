package com.example.arid;

import java.util.List;
import java.util.function.ToLongFunction;
import java.util.stream.Gatherers;

/** Prices from a service that refuses more than four calls at once. */
public final class Prices {
  private Prices() {}

  public static List<Long> all(List<String> skus, ToLongFunction<String> service) {
    return skus.stream().gather(Gatherers.mapConcurrent(4, service::applyAsLong)).toList();
  }
}
