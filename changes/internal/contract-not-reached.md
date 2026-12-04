- **The contract: a mutant its tests never reached.** Decision 71 adds the `NotReached` status, out
  of the score, for a mutant whose covering tests all passed without running it, as when a registry
  kept for the whole test process held the class from before the mutant was in. The events schema
  gains the status and `run-finished`'s `notReached`, and N101 records each edition's detection as
  pending.
