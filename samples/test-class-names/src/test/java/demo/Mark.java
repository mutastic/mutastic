package demo;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

// A mark the code knows by its simple name, as proptastic knows Spock's (proptastic's CallerTest).
@Retention(RetentionPolicy.RUNTIME)
@interface Mark {}
