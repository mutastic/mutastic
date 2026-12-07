- **A mutant only a test that fails with no mutant in reached says so.** When the false-catch guard
  left out such a test, a mutant no other test reached came back not covered with nothing more: its
  event had no reason and no card, and the formats said no test reaches its line, or called the
  test likely flaky. It's still not covered, but now names the test (`coveredOnlyBy`), gives the
  reason `covered only by a test that fails with no mutant in`, in mutation.json too, and has a card
  that says to fix that test; the text formats say `only <test> reached it, and it fails with no
  mutant in`.
