- **A class named like a test's copy is itself.** A test class in its code's package runs as a
  renamed copy, `PricingTest__m7`, and mutastic knew one by that look, so a project's own class
  named `Legacy__m2` was reported, and looked up, as `Legacy`. A copy is now known only by the names
  the worker made. Troubleshooting says what a test that checks its own class's name sees.
