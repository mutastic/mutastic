- **The tests come in two tiers.** A unit test starts no child process, opens no network
  connection and never waits on the wall clock; it may read checked-in fixtures and write under a
  temp dir or the build directory. `just test` runs those, and `just integration` the rest, from
  each module's `src/integrationTest/java`: the CLI's end-to-end tests, which CI's shards now run
  as `integrationTest`, and a few in the api, engine, Gradle, Maven and worker modules. A test in
  each module, `UnitTierTest`, follows each unit test's calls and fails one that can reach a
  process, a socket or a sleep, naming the path to it. Coverage counts both tiers, and the api's
  nightly run takes both through one `allTests` suite.
