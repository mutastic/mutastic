- **A caught mutant's check with no mutant in runs only up to the test that caught it.** Since
  1.4's order-dependent catches, each selection that caught a mutant ran again in full with no
  mutant in, though only the catching test and those before it decide the catch: mutastic's own
  engine share took twice as long. The tests after the catcher no longer run there.
