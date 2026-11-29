- **C6 is done, and C8 says what a column is in each edition.** The Rust edition lists `mutants`
  by source position too (mutastic-rs #196). Its columns come from its syntax tree, where the
  changed code starts, and Java's from the changed token in the source text, so the pricing
  fixture's `remove-conditional` mutants sit at the condition in Rust and at the operator in
  Java. C8 records that as an engine difference, and decision 34 says the column is each
  edition's own.
