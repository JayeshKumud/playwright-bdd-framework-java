@api @ftp @Sequential
Feature: FTP load test
  Sends every file of a project folder to the FTP server in parallel sets, each over its own connection.
  Skipped unless ftp.enabled=true: mvn test -Dftp.enabled=true -Dcucumber.filter.tags="@ftp"
  (FTP_HOST, FTP_USERNAME, FTP_PASSWORD and FTP_REMOTE_DIR give the server; see docs/ftp.md).

  @PRGBATR-1021
  Scenario: Send the load test files as configured
    When I upload the FTP load test files
    Then all FTP uploads succeeded

  @PRGBATR-1022
  Scenario: Send a folder in 8 parallel sets
    When I upload all files from "src/test/resources/ftp-load" to FTP in 8 parallel sets
    Then all FTP uploads succeeded
