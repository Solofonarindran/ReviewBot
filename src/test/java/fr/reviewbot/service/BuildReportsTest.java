package fr.reviewbot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildReportsTest {

    static final String SUREFIRE = """
            <?xml version="1.0" encoding="UTF-8"?>
            <testsuite name="a.b.CTest" tests="4" errors="1" skipped="1" failures="1">
              <testcase name="ok" classname="a.b.CTest" time="0.1"/>
              <testcase name="boom" classname="a.b.CTest"><failure message="expected 1" type="AssertionFailedError">trace
            at a.b.CTest.boom(CTest.java:12)</failure></testcase>
              <testcase name="crash" classname="a.b.CTest"><error type="NullPointerException"><![CDATA[npe <here>]]></error></testcase>
              <testcase name="skip" classname="a.b.CTest"><skipped/></testcase>
            </testsuite>
            """;

    static final String JACOCO = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <!DOCTYPE report PUBLIC "-//JACOCO//DTD Report 1.1//EN" "report.dtd">
            <report name="x"><package name="a/b"><sourcefile name="C.java">
              <line nr="3" mi="0" ci="2"/><line nr="4" mi="2" ci="0"/><line nr="5" mi="1" ci="1"/>
              <line nr="x" mi="1" ci="0"/><line nr="0" mi="1" ci="0"/>
            </sourcefile></package>
            <package name=""><sourcefile name="Root.java"><line nr="1" mi="1" ci="0"/></sourcefile></package></report>
            """;

    static final String SPOTBUGS = """
            <?xml version="1.0" encoding="UTF-8"?>
            <BugCollection version="4.9.8"><Project/>
              <BugInstance type="NP_NULL_ON_SOME_PATH" priority="1" category="CORRECTNESS">
                <Class classname="a.b.C"><SourceLine classname="a.b.C" start="1" end="50" sourcepath="a/b/C.java" primary="true"/></Class>
                <Method classname="a.b.C" name="m"><SourceLine classname="a.b.C" start="4" end="9" sourcepath="a/b/C.java"/></Method>
                <SourceLine classname="a.b.C" start="5" end="5" sourcepath="a/b/C.java" primary="true"/>
                <ShortMessage>Null pointer</ShortMessage>
                <LongMessage>Possible null pointer dereference in a.b.C.m()</LongMessage>
              </BugInstance>
              <BugInstance type="NO_LINE" priority="2" category="STYLE"><LongMessage>sans ligne</LongMessage></BugInstance>
            </BugCollection>
            """;

    @TempDir
    Path root;

    private void write(String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    @Test
    void surefireFailuresErrorsAndCounts() throws Exception {
        var counts = new int[1];

        var failures = BuildReports.parseTests(new ByteArrayInputStream(SUREFIRE.getBytes(StandardCharsets.UTF_8)), counts);

        assertThat(counts[0]).isEqualTo(3);
        assertThat(failures).hasSize(2);
        assertThat(failures.getFirst().testName()).isEqualTo("boom");
        assertThat(failures.get(0).message()).isEqualTo("expected 1");
        assertThat(failures.get(0).details()).contains("CTest.java:12");
        assertThat(failures.get(1).type()).isEqualTo("NullPointerException");
        assertThat(failures.get(1).details()).isEqualTo("npe <here>");
    }

    @Test
    void jacocoLinesAreCoveredOrNot() throws Exception {
        var files = BuildReports.parseCoverage(new ByteArrayInputStream(JACOCO.getBytes(StandardCharsets.UTF_8)));

        assertThat(files).hasSize(2);
        assertThat(files.getFirst().sourcePath()).isEqualTo("a/b/C.java");
        assertThat(files.getFirst().uncovered()).containsExactly(4);
        assertThat(files.getFirst().covered()).containsExactlyInAnyOrder(3, 5);
        assertThat(files.getFirst().isExecutable(4)).isTrue();
        assertThat(files.getFirst().isExecutable(99)).isFalse();
        assertThat(files.get(1).sourcePath()).isEqualTo("Root.java");
    }

    @Test
    void readsReportsOfSeveralModules() throws Exception {
        write("target/surefire-reports/TEST-a.b.CTest.xml", SUREFIRE);
        write("mod/target/surefire-reports/TEST-a.b.CTest.xml", SUREFIRE);
        write("target/site/jacoco/jacoco.xml", JACOCO);
        write("mod/target/site/jacoco/jacoco.xml", JACOCO);

        var tests = BuildReports.readTests(root).orElseThrow();
        var coverage = BuildReports.readCoverage(root).orElseThrow();

        assertThat(tests.executed()).isEqualTo(6);
        assertThat(tests.failures()).hasSize(4);
        assertThat(coverage.files()).hasSize(2);
        assertThat(coverage.forFile("mod/src/main/java/a/b/C.java")).isPresent();
        assertThat(coverage.forFile("a/b/C.java")).isPresent();
        assertThat(coverage.forFile("src/main/java/a/b/Other.java")).isEmpty();
    }

    @Test
    void noReportMeansEmpty() throws Exception {
        assertThat(BuildReports.readTests(root)).isEmpty();
        assertThat(BuildReports.readCoverage(root)).isEmpty();
    }

    @Test
    void reportsOutsideTargetAreIgnored() throws Exception {
        write("surefire-reports/TEST-x.xml", SUREFIRE);
        write("src/jacoco/jacoco.xml", JACOCO);

        assertThat(BuildReports.readTests(root)).isEmpty();
        assertThat(BuildReports.readCoverage(root)).isEmpty();
    }

    @Test
    void symbolicLinksAreNeverFollowed() throws Exception {
        Path secret = Files.createTempFile("secret", ".xml");
        try {
            Files.writeString(secret, SUREFIRE);
            Files.createDirectories(root.resolve("target/surefire-reports"));
            Files.createSymbolicLink(root.resolve("target/surefire-reports/TEST-link.xml"), secret);

            assertThat(BuildReports.readTests(root)).isEmpty();
        } finally {
            Files.deleteIfExists(secret);
        }
    }

    @Test
    void anExternalEntityIsNotResolved() throws Exception {
        Path secret = Files.createTempFile("secret", ".txt");
        try {
            Files.writeString(secret, "TOP-SECRET");
            write("target/surefire-reports/TEST-xxe.xml", "<?xml version=\"1.0\"?><!DOCTYPE t [<!ENTITY e SYSTEM \"file://"
                    + secret + "\">]><testsuite><testcase name=\"n\" classname=\"c\"><failure message=\"m\">&e;</failure>"
                    + "</testcase></testsuite>");

            var report = BuildReports.readTests(root);

            assertThat(report.map(r -> r.failures().toString()).orElse("")).doesNotContain("TOP-SECRET");
        } catch (IOException expectedWhenTheParserRefusesTheEntity) {
            assertThat(expectedWhenTheParserRefusesTheEntity.getMessage()).doesNotContain("TOP-SECRET");
        } finally {
            Files.deleteIfExists(secret);
        }
    }

    @Test
    void aBrokenReportIsAnIoError() throws Exception {
        write("target/surefire-reports/TEST-bad.xml", "<testsuite><testcase");

        assertThatThrownBy(() -> BuildReports.readTests(root)).isInstanceOf(IOException.class)
                .hasMessageContaining("TEST-bad.xml");
    }

    @Test
    void modelRecordsValidateTheirInput() {
        assertThatThrownBy(() -> new BuildReports.TestReport(-1, java.util.List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        var failure = new BuildReports.TestFailure("c", "t", null, null, null);
        assertThat(failure.message()).isEmpty();
        assertThat(new BuildReports.FileCoverage("A.java", Set.of(1), Set.of()).isExecutable(1)).isTrue();
    }

    @Test
    void spotbugsKeepsThePrimaryLineOfEachBugAndIgnoresBugsWithoutOne() throws Exception {
        var bugs = BuildReports.parseBugs(new ByteArrayInputStream(SPOTBUGS.getBytes(StandardCharsets.UTF_8)));

        assertThat(bugs).hasSize(1);
        var bug = bugs.getFirst();
        assertThat(bug.type()).isEqualTo("NP_NULL_ON_SOME_PATH");
        assertThat(bug.priority()).isEqualTo(1);
        assertThat(bug.category()).isEqualTo("CORRECTNESS");
        assertThat(bug.line()).isEqualTo(5);
        assertThat(bug.message()).isEqualTo("Possible null pointer dereference in a.b.C.m()");
        assertThat(bug.isIn("src/main/java/a/b/C.java")).isTrue();
        assertThat(bug.isIn("src/main/java/a/b/D.java")).isFalse();
    }

    @Test
    void readsTheSpotbugsReportUnderTarget() throws Exception {
        assertThat(BuildReports.readBugs(root)).isEmpty();
        write("target/spotbugsXml.xml", SPOTBUGS);

        assertThat(BuildReports.readBugs(root).orElseThrow()).hasSize(1);
    }

    @Test
    void errorProneWarningsAreExtractedFromJavacOutput() {
        String output = """
                src/main/java/a/b/C.java:12: warning: [UnusedVariable] The local variable 'x' is never read.
                    int x = 1;
                        ^
                    (see https://errorprone.info/bugpattern/UnusedVariable)
                src/main/java/a/b/D.java:3: error: [ReturnValueIgnored] Return value is ignored
                Note: Some input files use unchecked operations.
                """;

        var warnings = BuildReports.parseJavac(output);

        assertThat(warnings).hasSize(2);
        assertThat(warnings.getFirst().path()).isEqualTo("src/main/java/a/b/C.java");
        assertThat(warnings.getFirst().line()).isEqualTo(12);
        assertThat(warnings.getFirst().error()).isFalse();
        assertThat(warnings.get(0).rule()).isEqualTo("UnusedVariable");
        assertThat(warnings.get(1).error()).isTrue();
        assertThat(BuildReports.parseJavac("rien à signaler")).isEmpty();
    }
}

