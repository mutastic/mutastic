- **The editions' contract: decision 26 stops a hung test at its own limit side by side too.**
  libtest starts a binary's tests in name order, the next as each finishes, so its results say
  which tests are running and since when. On base64 a mutant whose one hung test ran beside 105
  others took 250 s to time out, and takes 10 s stopped at that test's limit, with no result
  changed. Swift's runner can't tell, and keeps to the run's limit.
