package demo

/// What a Tally says, on the JVM.
fun report(tally: Tally): String = if (tally.total == 100) "full" else "${tally.total}"
