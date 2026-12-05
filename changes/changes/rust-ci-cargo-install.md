- **Running in CI installs the Rust edition with Cargo.** The guide's Rust examples for GitHub
  Actions install it with `taiki-e/install-action`, `tool: cargo-mutastic`, which takes a
  release's build with cargo-binstall now the Rust edition is on crates.io as `cargo-mutastic`.
  GitLab's keep the installer. See
  [Running in CI](https://docs.mutastic.io/guides/ci/).
