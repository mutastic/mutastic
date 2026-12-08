- **ShownChangeTruthTest, KeptAridTest and AridRuleTest have a test for each fixture.** Each
  looped over every fixture in one test method, so mutastic ran them all for every mutant any one
  reached, and they caught last. mutastic knows a test by its method, so a parameterized row or a
  dynamic test would still run them all: each fixture is now a method of its own, the shared
  checks in nested classes. Every check is kept; the totals over all fixtures are now held per
  fixture.
