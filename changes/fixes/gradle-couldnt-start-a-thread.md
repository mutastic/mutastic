- **A Gradle build that couldn't start a thread ends the run, with what it said.** On a machine at
  its limit of threads, Gradle can say `OutOfMemoryError: unable to create native thread` and then
  wait for that thread forever, so mutastic showed `building gradle testClasses` until it was
  killed, and the Gradle client stayed behind. A build that says so and then nothing more for 60
  seconds is now ended, with the daemon it started, and the run fails as a build that doesn't
  compile does, quoting that line. A Gradle client still running when mutastic exits is ended too.
