- **A nested test class's tests show their source in the JSON and HTML reports.** A JUnit 5
  `@Nested` class, `PricingTest$Discounts`, was looked for in `PricingTest$Discounts.java`, so its
  entry in `testFiles` had no source and its tests no location. It's now read from its outermost
  class's file, `PricingTest.java`, and the classes of one file share its entry.
