- **The editions' contract gains an error case: every test left out by `--exclude-tests`.** A run
  whose names leave out every test stops with `no-tests`, naming what was left out, as the Java
  edition does since #283, rather than finding every mutant not covered and asking for a test.
