- **A suggested test holds with no mutant in.** The suggester called each input after the first only
  twice in a row, inside one clock tick, so a method whose answer moves with the clock, such as a
  price plus the time's nanoseconds, could answer the same both times. The card then suggested an
  assertion that failed on the code as it is. The input chosen is now called six more times, a
  millisecond apart, on the code and on the mutant, and the card suggests it only when both answer
  the same each time.
