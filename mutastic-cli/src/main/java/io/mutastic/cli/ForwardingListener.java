package io.mutastic.cli;

import io.mutastic.api.CoveragePass;
import io.mutastic.api.Listener;
import io.mutastic.api.Mutant;
import io.mutastic.api.MutantCost;
import io.mutastic.api.MutantResult;
import java.time.Duration;
import java.util.List;

/// Tells another listener all it hears. Something that hears more overrides a method and calls this
/// one's, so a new kind of event reaches progress without each such listener being changed.
class ForwardingListener implements Listener {
  private final Listener to;

  ForwardingListener(Listener to) {
    this.to = to;
  }

  @Override
  public void mutantsFound(int mutants) {
    to.mutantsFound(mutants);
  }

  @Override
  public void mutantsChosen(List<Mutant> mutants) {
    to.mutantsChosen(mutants);
  }

  @Override
  public void coverageProgress(int done, int planned) {
    to.coverageProgress(done, planned);
  }

  @Override
  public void testStarted(String test) {
    to.testStarted(test);
  }

  @Override
  public void coverageFinished(CoveragePass pass) {
    to.coverageFinished(pass);
  }

  @Override
  public void mutantsPlanned(int workers, Duration expected) {
    to.mutantsPlanned(workers, expected);
  }

  @Override
  public void mutantStarted(int worker, Mutant mutant, MutantCost cost) {
    to.mutantStarted(worker, mutant, cost);
  }

  @Override
  public void workerIdle(int worker) {
    to.workerIdle(worker);
  }

  @Override
  public void mutantFinished(MutantResult result) {
    to.mutantFinished(result);
  }

  @Override
  public void fileFinished(String topLevelClass, List<MutantResult> results) {
    to.fileFinished(topLevelClass, results);
  }

  @Override
  public void mutantRevised(MutantResult result) {
    to.mutantRevised(result);
  }

  @Override
  public void checking(String step, int done, int total) {
    to.checking(step, done, total);
  }
}
