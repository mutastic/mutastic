- **Lombok's `equals` and `canEqual` are skipped as generated before 1.18.34 too.** Lombok marks
  the members it writes `@lombok.Generated` from 1.18.34, and those were already skipped; an older
  Lombok marks nothing, so `@Data`'s and `@EqualsAndHashCode`'s `equals` and `canEqual` counted
  as code to test, with many survivors. They're now told by Lombok's `canEqual`, a protected
  method that's only `return other instanceof Self`, and skipped as generated (`Lombok wrote it`).
  A score can rise or fall: a Spring Boot 2.6 project on Lombok 1.18.22 goes from 19.0% to 22.1%.
