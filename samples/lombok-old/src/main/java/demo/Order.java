package demo;

import lombok.Data;

/// An order and what it costs: a tenth off from 100.
@Data
public class Order {
  private final String id;
  private final int total;

  public int price() {
    return total >= 100 ? total - total / 10 : total;
  }
}
