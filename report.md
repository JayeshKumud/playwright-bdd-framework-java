# JsonReporter: fixes for the hang ("worker is null")

Copy the class below over your `JsonReporter`. Keep your own `package` line and imports, and add one import:

```java
import io.cucumber.plugin.event.Status; // [1]
```

Each change is marked in the code with its number, like `// [2]`.

| # | Change |
|---|---|
| 1 | Import `Status`, used by change 7. |
| 2 | `handleTestRunFinished`: one `try` around the whole method, so the summary part is covered too. |
| 3 | `handleTestSourceRead`, `handleTestCaseStarted`, `handleTestStepFinished`: a `try`, so an error is logged with its stack trace instead of stopping the scenario. |
| 4 | `handleTestSourceRead`: keeps a feature even when "Feature:" is not found, named after its file. |
| 5 | `handleTestCaseStarted`: logs and skips a scenario whose feature is missing, instead of a NullPointerException. |
| 6 | `handleTestStepFinished`: skips a step of an unknown scenario, and reads the feature name without a NullPointerException. |
| 7 | Compares the step status with `Status.FAILED` / `Status.PASSED` instead of `==` on text. |
| 8 | Removed `if (argument != null)` inside `instanceof`, which can never be null there. |
| 9 | Removed the commented-out old code and the unused `Iterator mapIterator` line. |

`printTestExecutionSummary` and `handleTestCaseFinished` are as you had them.

After running, search the log for `JsonReporter failed in`: each one names the method and has the stack trace of the real error.

```java
public class JsonReporter implements ConcurrentEventListener {
    private static final Logger logger = LoggerFactory.getLogger(JsonReporter.class);
    public static JSONObject testExecutionSummaryJO = new JSONObject();
    private final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final Map<URI, Feature> featureResults = new ConcurrentHashMap<>();
    private final Map<UUID, Scenario> scenarioReferences = new ConcurrentHashMap<>();
    private ZonedDateTime testStartTimestamp;

    @Override
    public void setEventPublisher(EventPublisher publisher) {
        publisher.registerHandlerFor(
            TestRunFinished.class,
            this::handleTestRunFinished);
        publisher.registerHandlerFor(
            TestCaseStarted.class,
            this::handleTestCaseStarted);
        publisher.registerHandlerFor(
            TestStepFinished.class,
            this::handleTestStepFinished);
        publisher.registerHandlerFor(
            TestCaseFinished.class,
            this::handleTestCaseFinished);
        publisher.registerHandlerFor(
            TestSourceRead.class,
            this::handleTestSourceRead);
    }

    private synchronized void handleTestRunFinished(TestRunFinished event) {
        try { // [2]
            long testRunDuration = calculateTotalTime(testStartTimestamp, event.getInstant().atZone(ZoneId.systemDefault()));
            TestRun testRun = TestRun.builder()
                .testStartTimestamp(testStartTimestamp.format(formatter))
                .totalTestRunDuration(testRunDuration).build();

            ObjectMapper objectMapper = new ObjectMapper();
            featureResults.values().forEach(feature -> feature.getScenarios()
                .forEach(scenario -> {
                    // removing steps from scenarios so we don't print them twice
                    scenario.getSteps().clear();
                    try {
                        System.out.println(objectMapper.writeValueAsString(scenario));
                    } catch (JsonProcessingException e) {
                        logger.error("error printing json" + e);
                    }
                }));

            System.out.println(objectMapper.writeValueAsString(testRun));
            printTestExecutionSummary(featureResults.values(), testRunDuration);
            Map<String, String> appEnvVars = System
                .getenv()
                .entrySet()
                .stream()
                .filter(entry -> entry.getKey().startsWith("app-") || entry.getKey().startsWith("fe-"))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
            appEnvVars.put("testStartTimestamp", testStartTimestamp.format(formatter));
            System.out.println(appEnvVars);
        } catch (JsonProcessingException | RuntimeException e) { // [2]
            logger.error("JsonReporter failed in handleTestRunFinished", e);
        }
    }

    public void printTestExecutionSummary(Collection<Feature> features, long testRunDuration) {
        logger.info("getenv(): " + System.getenv());
        String featureTag = "";
        String environment = "";
        String commitId = "";
        String cluster = "";
        String applicationName = "";
        String applicationVersion = "";
        String prNumber = "";

        featureTag = System.getenv("TAG_NAME");
        if (featureTag == null || featureTag.trim().isEmpty()) {
            Map<String, String> standardTagMap = AllurePublisher.getStandardAllureTagMap();
            String currentTag = System.getProperty("current.tag", "UNKNOWN");
            featureTag = standardTagMap.get(currentTag.trim().toLowerCase());
        }
        cluster = System.getenv().get("CLUSTER");
        environment = System.getenv().get("environment");
        commitId = System.getenv().get("COMMIT_ID");
        applicationName = System.getenv().get("APP_REPO");
        applicationVersion = System.getenv().get("APP_VERSION");
        prNumber = System.getenv().get("PULLREQ_NO");
        Iterator<Feature> featureIterator = features.iterator();
        int totalTests = 0;
        int passedTests = 0;
        int failedTests = 0;
        int skippedTests = 0;
        int totalFeatures = 0;
        while (featureIterator.hasNext()) {
            Feature feature = featureIterator.next();
            if (feature.getScenarios().size() > 0) {
                totalFeatures++;
                logger.info("Feature Name: " + feature.getFeatureName());
                List<Scenario> scenariosList = feature.getScenarios();
                Map<String, String> resultMap = new HashMap<String, String>();
                for (int i = 0; i < scenariosList.size(); i++) {
                    Scenario scenario = scenariosList.get(i);
                    final String scenarioName = scenario.getScenarioName();
                    logger.info("scenarioName: " + scenarioName);
                    logger.info("scenario getSteps size: " + scenario.getSteps().size());
                    logger.info("scenario getSteps: " + scenario.getSteps());
                    final String scenarioStatus = scenario.getScenarioStatus() == null ? "UNKNOWN" : scenario.getScenarioStatus();
                    if (scenario.getScenarioStatus() == null) {
                        logger.warn("No status for scenario {} it started but did not finish", scenarioName);
                    }
                    resultMap.put(scenarioName, scenarioStatus);
                    logger.info("scenarioStatus: " + scenarioStatus);
                }
                totalTests = totalTests + resultMap.size();
                for (Map.Entry<String, String> entry : resultMap.entrySet()) {
                    if ("PASSED".equals(entry.getValue())) {
                        passedTests++;
                    } else if ("FAILED".equals(entry.getValue())) {
                        failedTests++;
                    } else {
                        skippedTests++; // Also UNKNOWN: a scenario without a status
                    }
                }
            }
        }
        logger.info("TestDuration: " + testRunDuration);
        double totalminutes = Math.floor(testRunDuration / 60);
        float totalSeconds = testRunDuration % 60;
        String featureDuration = String.format("%.0f", totalminutes) + " min " + String.format("%.0f", totalSeconds) + " sec";
        LocalDateTime localDateTime = LocalDateTime.now();
        final String currentDate = localDateTime.getDayOfMonth() + "-" + localDateTime.getMonth() + "-" + localDateTime.getYear();
        // Effective tests (excluding skipped)
        int executedTests = totalTests - skippedTests;
        double passPercentage = executedTests == 0
            ? 0.0
            : (passedTests * 100.0 / executedTests);
        // Round to 2 decimal places
        passPercentage = Math.round(passPercentage * 100.0) / 100.0;
        double failedPercentage = 100.0 - passPercentage;

        testExecutionSummaryJO.put("Date", currentDate);
        testExecutionSummaryJO.put("Cluster", cluster);
        testExecutionSummaryJO.put("Environment", environment);
        testExecutionSummaryJO.put("Application Name", applicationName);
        testExecutionSummaryJO.put("Application Tag", applicationVersion);
        testExecutionSummaryJO.put("Commit Id", commitId);
        testExecutionSummaryJO.put("Feature", featureTag);
        testExecutionSummaryJO.put("PULLREQ_NO", prNumber);
        testExecutionSummaryJO.put("Duration", featureDuration);
        testExecutionSummaryJO.put("Total Tests", totalTests);
        testExecutionSummaryJO.put("Passed Tests", passedTests);
        testExecutionSummaryJO.put("Failed Tests", failedTests);
        testExecutionSummaryJO.put("Skipped Tests", skippedTests);
        testExecutionSummaryJO.put("Passed Percentage", passPercentage);
        testExecutionSummaryJO.put("Failed Percentage", failedPercentage);
    }

    private synchronized void handleTestSourceRead(TestSourceRead event) {
        try { // [3]
            testStartTimestamp = event.getInstant().atZone(ZoneId.systemDefault());
            String source = event.getSource();
            Matcher matcher = Pattern.compile("Feature:\\s*(.*)").matcher(source);
            String featureName = matcher.find() ? matcher.group(1).trim() : String.valueOf(event.getUri()); // [4]
            Feature feature = Feature.builder()
                .featureName(featureName) // [4]
                .scenarios(new ArrayList<>())
                .testStartTimestamp(testStartTimestamp.format(formatter))
                .build();
            featureResults.put(event.getUri(), feature);
        } catch (RuntimeException e) { // [3]
            logger.error("JsonReporter failed in handleTestSourceRead", e);
        }
    }

    private synchronized void handleTestCaseStarted(TestCaseStarted event) {
        try { // [3]
            Feature feature = featureResults.get(event.getTestCase().getUri()); // [5]
            if (feature == null) { // [5]
                logger.warn("JsonReporter: no feature read for {}", event.getTestCase().getUri());
                return;
            }
            Scenario scenario = Scenario.builder()
                .steps(new ArrayList<>())
                .scenarioFeatureName(feature.getFeatureName()) // [5]
                .startTime(testStartTimestamp.format(formatter))
                .build();
            String pattern = "feature:(\\d+)";
            Pattern compiledPattern = Pattern.compile(pattern);
            Matcher matcher = compiledPattern.matcher(event.getTestCase().getScenarioDesignation());

            if (matcher.find()) {
                scenario.setScenarioName(event.getTestCase().getName() + " - Line: " + matcher.group(1));
            } else {
                scenario.setScenarioName(event.getTestCase().getName());
            }

            feature.getScenarios().add(scenario); // [5]
            scenarioReferences.put(event.getTestCase().getId(), scenario);
        } catch (RuntimeException e) { // [3]
            logger.error("JsonReporter failed in handleTestCaseStarted", e);
        }
    }

    private synchronized void handleTestStepFinished(TestStepFinished event) {
        try { // [3]
            if (event.getTestStep() instanceof PickleStepTestStep pickleStep) {

                String stepText = ((PickleStepTestStep) event.getTestStep()).getStep()
                    .getText()
                    .replaceAll("\"", "");
                Scenario scenarioReference = scenarioReferences.get(
                    event.getTestCase().getId());
                if (scenarioReference == null) { // [6]
                    logger.warn("JsonReporter: step of an unknown scenario: {}", event.getTestCase().getName());
                    return;
                }
                Feature feature = featureResults.get(event.getTestCase().getUri()); // [6]
                Result result = event.getResult();
                Step step = Step.builder()
                    .stepText(stepText)
                    .stepDuration(String.valueOf(result.getDuration().toMillis()))
                    .stepStatus(result.getStatus().name())
                    .startTime(event.getInstant().atZone(ZoneId.systemDefault()).format(formatter))
                    .testStartTimestamp(testStartTimestamp.format(formatter))
                    .stepTimestamp(System.currentTimeMillis())
                    .stepFailed(result.getStatus() == Status.FAILED ? 1 : 0) // [7]
                    .stepPassed(result.getStatus() == Status.PASSED ? 1 : 0) // [7]
                    .stepPosition(scenarioReference.getSteps().size())
                    .stepScenarioName(scenarioReference.getScenarioName())
                    .stepFeatureName(feature == null ? "" : feature.getFeatureName()) // [6]
                    .stepError(result.getError() != null ? result.getError().getMessage() : null)
                    .stepStacktrace(result.getError() != null
                        ? result.getError().getStackTrace()
                        : null)
                    .build();

                // Handle data table arguments
                StepArgument argument = pickleStep.getStep().getArgument();
                if (argument instanceof DataTableArgument) { // [8]
                    step.setStepDataTable(convertDataTable((DataTableArgument) argument).toString());
                }

                ObjectMapper objectMapper = new ObjectMapper();
                String json;
                try {
                    json = objectMapper.writeValueAsString(step);
                    System.out.println(json);
                } catch (JsonProcessingException e) {
                    logger.error("error printing json" + e);
                }

                scenarioReference.getSteps().add(step); // [6]
            }
        } catch (RuntimeException e) { // [3]
            logger.error("JsonReporter failed in handleTestStepFinished", e);
        }
    }

    private synchronized void handleTestCaseFinished(TestCaseFinished event) {
        try {
            Scenario scenario = scenarioReferences.get(event.getTestCase().getId());
            if (scenario == null) {
                logger.warn("Finished scenario could not be found: {}", event.getTestCase().getName());
                return;
            }
            Result result = event.getResult();
            scenario.setScenarioStatus(result.getStatus().name()); // FIRST, PASSED: FAILED, SKIPPED..

            scenario.setScenarioFailed(result.getStatus().name().equals("FAILED") ? 1 : 0);
            scenario.setScenarioPassed(result.getStatus().name().equals("PASSED") ? 1 : 0);
            scenario.setTestStartTimestamp(testStartTimestamp.format(formatter));
            scenario.setTags(event.getTestCase().getTags());
            scenario.setScenarioDuration(result.getDuration().toMillis());
            scenario.setScenarioError(result.getError() == null ? "" : result.getError().toString());
            scenario.setScenarioStacktrace(result.getError() == null ? null : result.getError().getStackTrace());
        } catch (RuntimeException exception) {
            logger.error("Could not record finish scenario", exception);
        }
    }

    private Long calculateTotalTime(ZonedDateTime testStartTimestamp, ZonedDateTime time) {
        Duration duration = Duration.between(testStartTimestamp, time);
        return duration.getSeconds();
    }

    private JSONArray convertDataTable(DataTableArgument dataTable) {
        List<List<String>> cells = dataTable.cells();
        JSONArray array = new JSONArray();
        for (List<String> row : cells) {
            JSONArray arrayRow = new JSONArray();
            for (String cell : row) {
                arrayRow.put(cell);
            }
            array.put(arrayRow);
        }
        return array;
    }

    public boolean isJson(String json) {
        try {
            new JSONObject(json);
        } catch (JSONException e) {
            return false;
        }
        return true;
    }
}
```
