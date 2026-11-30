- **How each build plugin spells a command is its build tool's.** The docs' Gradle and Maven
  forms of a `mutastic` command (`./gradlew :core:mutasticRun -Pmutastic.threshold=70`, `mvn
  mutastic:run -Dmutastic.threshold=70 -pl core`) and of a build-file setting were written by the
  CLI's `Runners`; each `BuildTool` now spells its own (`pluginCommand`, `pluginSetting`), so a
  new build tool brings its plugin's words with it. The docs model is unchanged.
