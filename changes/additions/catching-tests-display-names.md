- **A test that catches a mutant is named beside its display name.** Where the test's code gives it
  one, JUnit's `@DisplayName` on the method or a TestNG `@Test`'s `description`, `verify`, `run
  --only`, `explain` and the HTML report name it after its method, quoted and escaped as a Java
  string: `is caught by com.example.PricingTest#bigOrders ("big orders pay less")`. The events
  have it as `caughtByDisplayName`, after `caughtBy`, and mutation.json as
  `mutastic.caughtByDisplayName`, both added within their v1 schemas; `caughtBy` and every other
  name of a test are as they were. A class's `@DisplayName`, a generated name and JUnit 4 give
  none. Contract decision 83; see
  [Display names](https://docs.mutastic.io/concepts/results/#display-names).
