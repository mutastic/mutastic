- **A proptastic property whose test has a display name names its caught input.** proptastic
  shows a JUnit `@DisplayName` or a TestNG `description` after the test's name in its failure's
  header, quoted as a Java string: `keepsSize ("keeps every element") failed after 3 tries (seed
  0x5eed)`. mutastic read the header as one word before `failed`, so such a failure named no caught
  input. Both headers are read, the quoted name with its escaped quotes and backslashes.
