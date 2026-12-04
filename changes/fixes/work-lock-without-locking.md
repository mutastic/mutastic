- **A run goes on where the file system can't lock files.** On a file system that doesn't support
  locking, a network mount say, a run stopped with an I/O error taking its work directory's lock.
  It now holds no lock and goes on, as decision 41 says and the Rust edition does; any other error
  taking the lock still stops it.
