- **A boundary the test before it already decides is skipped as `equivalent:`.** In `if (a > 0 ||
  a > 2)`, `a > 2` made `a >= 2` differs only at 2, where `a > 0` already holds, so no test could
  catch it, though its card asked for a test at 2. The same goes for an `&&` whose earlier test
  fails at the edge. Proved from the bytecode, for an `int` local compared with a constant. Scores
  can go up; no id changes. See [Equivalent
  mutants](https://docs.mutastic.io/concepts/equivalence/).
