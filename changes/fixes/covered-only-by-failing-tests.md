- **A mutant only a test that fails without the mutant reached says so.** When the false-catch
  guard left out such a test, a mutant no other test reached came back not covered with nothing
  more: its event had no reason and no card, and the formats said no test reaches its line, or
  called the test likely flaky. It's still not covered, but now names the test (`coveredOnlyBy`),
  gives the reason `covered only by a test that fails without the mutant`, in mutation.json too,
  and has a card of its own, out of the lines no test reaches: the test fails even without the
  mutant, so nothing could catch the change; make it pass on its own, then run the mutant again.
