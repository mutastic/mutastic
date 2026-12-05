- **A test that checks what QuickTheories or Kotest shrank a failure to judges the code again.**
  mutastic turned their shrinking off for every mutant's run and for its check of the unmutated
  code, so a test that catches a property's failure and checks the smallest failing input failed
  whatever the code did: the false-catch guard set it aside, and every mutant it would have caught
  lost that catch. Every framework now shrinks as your build has it in every run, as proptastic
  already did, and a card names the input it shrank to in a full run too, not the first that
  failed. A caught mutant's tests take as long as your shrinking does.
