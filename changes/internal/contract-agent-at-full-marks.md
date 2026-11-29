- **The editions' contract checks the agent format at 100%.** Its check ran only on the pricing
  fixture, which has a missed mutant, so it never saw that the Rust edition still writes `rules:`
  and `decline:` when every mutant is caught. Decision 35 says the verdict comes alone there, and
  `output.agent.caught` checks it on pricing run without its one missed operator, in each edition.
