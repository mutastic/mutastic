- **The contract: proptastic's settings are pinned in every test process.** Decision 31 adds
  `PROPTASTIC_PROFILE=local`, `PROPTASTIC_TRIES` empty, `PROPTASTIC_REDRAWS=0`,
  `PROPTASTIC_SHRINK=true`, `PROPTASTIC_BUDGET` empty and `PROPTASTIC_CERTAINTY` empty to the
  variables each edition sets, after the project's own, so a run's result doesn't hang on the shell
  it's started from. N110 records Java and Rust as pending for 1.5.1; Swift has no proptastic.
