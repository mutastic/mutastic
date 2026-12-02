- **The contract holds what keeps a mutant's id.** Its `ids` entry says a line break, a comment or
  more spaces in the code a mutant changes keep every id, and each edition checks it: it lists its
  fixture's mutants, makes its binding's edit of the fixture, a condition broken over two lines with
  a comment, and lists the same ids again (`ContractTest`).
