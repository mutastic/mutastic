- **The contract: proptastic's profile, tries and redraws are pinned in every test process.**
  Decision 31 adds `PROPTASTIC_PROFILE=local`, `PROPTASTIC_TRIES` empty and
  `PROPTASTIC_REDRAWS=0` to the variables each edition sets, so a run's result doesn't hang on the
  shell it's started from. N110 records Java and Rust as pending for 1.5.1.
