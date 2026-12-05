- **A test that checks what proptastic shrank a failure to judges the code again.** mutastic
  turned proptastic's shrinking off for every mutant's run and for its check of the unmutated code,
  so a test that catches a property's failure and checks the smallest counterexample, as
  proptastic's own tests do, failed whatever the code did: the false-catch guard set it aside, and
  every mutant it would have caught lost that catch. proptastic now shrinks as your build has it in
  every run, and a card names the input it shrank to in a full run too.
