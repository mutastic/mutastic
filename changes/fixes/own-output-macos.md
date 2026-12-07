- **On macOS, the run's own output is no longer taken for the tests'.** `mutastic run > out.jsonl`
  in a project's directory still noted "tests write out.jsonl in the working directory" and ran
  every mutant on one worker, as macOS reads `/dev/stdout` with the file's inode but another
  device. The run now knows its output there by the inode.
