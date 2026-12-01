package fantasy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.Test;

/** Tests the new features added during Sprint 2. */
public class Sprint2Test {

    @Test
    // Check that batter statistics are displayed.
    public void playerStatsShowBattingNumbers() {
        FantasyDraft program = createExampleProgram();

        String result =
                program.dispatchCommand("STATS \"Diaz, Yandy\"");

        assertTrue(result.contains("Player: Diaz, Yandy"));
        assertTrue(result.contains("BA: 0.32"));
        assertTrue(result.contains("OBP: 0.4"));
        assertTrue(result.contains("Position: 1B"));
    }

    @Test
    // Check that pitcher statistics are displayed.
    public void playerStatsShowPitchingNumbers() {
        FantasyDraft program = createExampleProgram();

        String result =
                program.dispatchCommand("STATS \"Cole, G\"");

        assertTrue(result.contains("IP: 209.0"));
        assertTrue(result.contains("ERA: 2.63"));
        assertTrue(result.contains("Position: P"));
    }

    @Test
    // Check unknown and ambiguous player names.
    public void playerStatsRejectUnknownAndAmbiguousNames() {
        FantasyDraft program = createExampleProgram();

        assertTrue(program.dispatchCommand("STATS \"Nobody\"")
                .contains("not found"));

        assertTrue(program.dispatchCommand("STATS \"Diaz\"")
                .contains("More than one"));
    }

    @Test
    // Check multiplication before addition.
    public void hitterEvaluationUsesCorrectMathOrder() {
        SimpleEvaluation formula = new SimpleEvaluation(
                "1.5*OBP+BA", Database.getBatterStats());

        Player batter = examplePlayer(
                "Diaz, Yandy", "1B",
                Map.of("OBP", 0.400, "BA", 0.320));

        assertEquals(
                0.920, formula.calculate(batter), 0.00001);
    }

    @Test
    // Check multiplication before subtraction.
    public void pitcherEvaluationUsesCorrectMathOrder() {
        SimpleEvaluation formula = new SimpleEvaluation(
                "2*IP-ERA", Database.getPitcherStats());

        Player pitcher = examplePlayer(
                "Cole, Gerrit", "P",
                Map.of("IP", 209.0, "ERA", 2.63));

        assertEquals(
                415.37, formula.calculate(pitcher), 0.00001);
    }

    @Test
    // Check valid and invalid evaluation formulas.
    public void evaluationCommandsAcceptFormulasAndRejectBadStats() {
        FantasyDraft program = createExampleProgram();

        assertTrue(program.dispatchCommand("EVALFUN 1.5*OBP+BA")
                .contains("changed"));

        assertTrue(program.dispatchCommand("PEVALFUN 2*IP-ERA")
                .contains("changed"));

        assertTrue(program.dispatchCommand("PEVALFUN XYZ")
                .contains("Unknown statistic"));

        assertTrue(program.dispatchCommand("POVERALL")
                .contains("Cole, Gerrit"));
    }

    @Test
    // Check that RESTORE replaces the existing draft.
    public void restoreReplacesOldPicks() throws IOException {
        FantasyDraft program = createExampleProgram();

        assertTrue(program.dispatchCommand(
                "IDRAFT \"Judge, Aaron\"").contains("team A"));

        Path file = Files.createTempFile(
                "jb-restore-", ".fantasy.txt");

        try {
            Files.writeString(file,
                    "EVALFUN OBP+BA\n"
                    + "PEVALFUN 2*IP-ERA\n"
                    + "ODRAFT \"Diaz, Yandy\" A\n"
                    + "ODRAFT \"Cole, Gerrit\" B\n");

            String response = program.dispatchCommand(
                    "RESTORE \"" + file + "\"");

            assertTrue(response,
                    response.contains("Restored draft"));

            assertTrue(program.dispatchCommand("TEAM A")
                    .contains("Diaz, Yandy"));

            assertFalse(program.dispatchCommand("TEAM A")
                    .contains("Judge, Aaron"));

            assertTrue(program.dispatchCommand("TEAM B")
                    .contains("Cole, Gerrit"));

        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    // Check that an invalid file does not erase the draft.
    public void badRestoreDoesNotChangeExistingDraft()
            throws IOException {

        FantasyDraft program = createExampleProgram();

        assertTrue(program.dispatchCommand(
                "IDRAFT \"Judge, Aaron\"").contains("team A"));

        Path file = Files.createTempFile(
                "jb-bad-restore-", ".fantasy.txt");

        try {
            Files.writeString(file,
                    "ODRAFT \"Diaz, Yandy\" A\n"
                    + "ODRAFT \"Diaz, Yandy\" B\n");

            assertTrue(program.dispatchCommand(
                    "RESTORE \"" + file + "\"")
                    .contains("Could not restore"));

            assertTrue(program.dispatchCommand("TEAM A")
                    .contains("Judge, Aaron"));

        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Test
    // Check that duplicate draft prevention still works.
    public void originalDuplicatePreventionStillWorks() {
        FantasyDraft program = createExampleProgram();

        assertTrue(program.dispatchCommand(
                "IDRAFT \"Diaz, Yandy\"").contains("team A"));

        assertTrue(program.dispatchCommand(
                "ODRAFT \"Diaz, Yandy\" B")
                .contains("already drafted"));

        assertEquals("", program.dispatchCommand("QUIT"));
    }

    // Create a small group of example players for testing.
    private FantasyDraft createExampleProgram() {
        FantasyDraft program = new FantasyDraft();

        program.registerAvailablePlayer(examplePlayer(
                "Diaz, Yandy", "1B",
                Map.of("BA", 0.320, "OBP", 0.400,
                        "AB", 500.0, "SLG", 0.500,
                        "HR", 20.0, "SB", 1.0)));

        program.registerAvailablePlayer(examplePlayer(
                "Diaz, Yair", "2B", Map.of()));

        program.registerAvailablePlayer(examplePlayer(
                "Judge, Aaron", "RF", Map.of()));

        program.registerAvailablePlayer(examplePlayer(
                "Cole, Gerrit", "P",
                Map.of("IP", 209.0, "ERA", 2.63,
                        "W", 15.0, "L", 4.0,
                        "SO", 222.0, "WHIP", 0.98)));

        return program;
    }

    // Create a player using test statistics.
    private Player examplePlayer(
            String name,
            String position,
            Map<String, Double> stats) {

        return new Player(
                new ExampleStats(name, position, stats));
    }

    // Store simple player statistics for the tests.
    private static class ExampleStats implements PlayerStats {

        private final String name;
        private final String position;
        private final Map<String, Double> stats;

        ExampleStats(
                String name,
                String position,
                Map<String, Double> stats) {

            this.name = name;
            this.position = position;
            this.stats = stats;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public String getPosition() {
            return position;
        }

        @Override
        public String getTeam() {
            return "NYY";
        }

        @Override
        public int getRk() {
            return 1;
        }

        @Override
        public double getStat(String statistic) {
            return stats.getOrDefault(statistic, 0.0);
        }

        @Override
        public void setStat(int column, Object value) {
            // Test statistics do not change.
        }
    }
}
