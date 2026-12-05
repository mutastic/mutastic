- **The contract: proptastic shrinks as the build has it.** Decision 31 no longer turns
  proptastic's shrinking off on a mutant's run (`PROPTASTIC_SHRINK`, `proptastic.shrink`): a test
  that checks what a failure shrank to failed whatever the code did, so the false-catch guard set it
  aside and its catches were lost, or in the Rust edition, whose guard shrank, it caught every
  mutant it reached. Its caught input is the one it shrank to in every run, and decision 25 says
  proptastic is the exception to turning shrinking off.
