- **The contract's walk-up case runs in each edition's own layout, and Swift walks up.** The
  error case `subdir` runs `{dir}/{subdir}`, a directory each binding names inside its fixture
  (`src` for Java and Rust, `Sources/Pricing` for Swift), where it ran `{dir}/src`, a directory the
  Swift sample hasn't. With mutastic-swift walking up to the package as decision 6 says, S6 is
  gone.
