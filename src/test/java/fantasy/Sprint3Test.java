package fantasy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class Sprint3Test {
    @Rule
    public TemporaryFolder files = new TemporaryFolder();

    @Test
    public void weightsAffectOnlyTheirSpecifiedRankingsAndReplaceCorrectly() {
        FantasyDraft app = withMlbData();
        String firstBasemen = app.dispatchCommand("OVERALL 1B");
        String baseline = app.dispatchCommand("OVERALL");
        String pitchers = app.dispatchCommand("POVERALL");

        app.dispatchCommand("WEIGHT 1B 5");
        assertTrue(app.dispatchCommand("OVERALL").startsWith("Tristan Gray"));
        assertEquals(firstBasemen, app.dispatchCommand("OVERALL 1B"));
        app.dispatchCommand("WEIGHT SS 2");
        assertTrue(app.dispatchCommand("OVERALL").startsWith("Tristan Gray"));
        String weightedPositions = app.dispatchCommand("OVERALL");
        assertTrue(app.dispatchCommand("WEIGHT 1B 1 RF 0").contains("Invalid weight"));
        assertEquals(weightedPositions, app.dispatchCommand("OVERALL"));
        assertFalse(baseline.equals(weightedPositions));

        app.dispatchCommand("EVALFUN AVG+OBP");
        String unweighted = app.dispatchCommand("OVERALL 1B");
        app.dispatchCommand("SWEIGHT BA 2");
        assertFalse(unweighted.equals(app.dispatchCommand("OVERALL 1B")));
        app.dispatchCommand("SWEIGHT OBP 1");
        assertEquals(unweighted, app.dispatchCommand("OVERALL 1B"));
        app.dispatchCommand("SWEIGHT AVG 0");
        assertFalse(unweighted.equals(app.dispatchCommand("OVERALL 1B")));
        app.dispatchCommand("EVALFUN AVG+OBP");
        assertEquals(unweighted, app.dispatchCommand("OVERALL 1B"));
        assertEquals(pitchers, app.dispatchCommand("POVERALL"));
    }

    @Test
    public void saveAndRestoreKeepTurnPicksFormulasAndWeights() throws Exception {
        Path filename = files.getRoot().toPath().resolve("first round");
        String quoted = "\"" + filename + "\"";
        FantasyDraft app = withMlbData();
        String output = run(app, "ODRAFT \"Cole, G\" B\n"
                + "IDRAFT \"Diaz, Yandy\"\n"
                + "IDRAFT \"Cole, G\"\n"
                + "ODRAFT \"Cole, G\" C\n"
                + "ODRAFT \"Cole, G\" B\n"
                + "EVALFUN OBP+BA\nPEVALFUN 2*IP-ERA\n"
                + "WEIGHT 1B 2\nSWEIGHT AVG .5\n"
                + "SAVE " + quoted + "\nQUIT\nn\n");

        assertTrue(output.contains("Your turn: It's your turn to draft"));
        assertTrue(output.contains("Opponent B's turn: It is B's turn to draft, use ODRAFT to record"));
        assertTrue(output.contains("Opponent C's turn: Fantasy draft state saved to file."));
        assertTrue(output.contains("Would you like to save? (y/n)"));
        assertTrue(Files.readString(Path.of(filename + ".fantasy.txt")).contains("TURN C"));

        FantasyDraft restored = withMlbData();
        String restoredOutput = run(restored, "RESTORE " + quoted + "\nTEAM A\nSTARS B\nQUIT\nn\n");
        assertTrue(restoredOutput.contains("Opponent C's turn: Team A\n1B: Yandy Díaz"));
        assertTrue(restoredOutput.contains("Opponent C's turn: Team B\nP1: Gerrit Cole"));
        assertEquals(app.dispatchCommand("OVERALL"), restored.dispatchCommand("OVERALL"));
        assertEquals(app.dispatchCommand("POVERALL"), restored.dispatchCommand("POVERALL"));

        String last = run(restored, "ODRAFT \"Civale, A\" C\n"
                + "ODRAFT \"Bassitt, C\" D\nHELP\nQUIT\ny\n" + filename + "\n");
        assertTrue(last.contains("Your turn: OVERALL [position]"));
        assertTrue(last.contains("Enter a filename:"));
        assertTrue(last.contains("Fantasy draft state saved to file."));
        assertTrue(Files.readString(Path.of(filename + ".fantasy.txt")).contains("TURN A"));
    }

    @Test
    public void rejectedPickDoesNotAdvanceTurn() {
        FantasyDraft app = withMlbData();
        String output = run(app, "IDRAFT \"Cole, G\"\nODRAFT \"Cole, G\" B\n"
                + "ODRAFT \"Bassitt, C\" B\nTEAM B\nQUIT\nn\n");
        assertTrue(output.contains("Opponent B's turn: Gerrit Cole is already drafted"));
        assertTrue(output.contains("Opponent B's turn: Chris Bassitt has been drafted to team B."));
        assertTrue(output.contains("Opponent C's turn: Team B\nP1: Chris Bassitt"));
    }

    // Check that batting and pitching statistics are displayed.
    @Test
    public void statsShowBattingAndPitchingInformation() {
        FantasyDraft app = withMlbData();

        String batter = app.dispatchCommand("STATS \"Diaz, Yandy\"");
        assertTrue(batter.contains("BA:"));
        assertTrue(batter.contains("RBI:"));
        assertTrue(batter.contains("OPS:"));

        String pitcher = app.dispatchCommand("STATS \"Cole, G\"");
        assertTrue(pitcher.contains("ERA:"));
        assertTrue(pitcher.contains("GS:"));
        assertTrue(pitcher.contains("SO/W:"));

        assertTrue(app.dispatchCommand("STATS \"Nobody\"")
                .contains("not found"));
    }

    // Check that evaluation formulas change player rankings.
    @Test
    public void evaluationFormulasChangeRankings() {
        FantasyDraft app = withMlbData();

        String originalBatters = app.dispatchCommand("OVERALL 1B");
        String originalPitchers = app.dispatchCommand("POVERALL");

        app.dispatchCommand("EVALFUN OBP+BA");
        app.dispatchCommand("PEVALFUN 2*IP-ERA");

        assertFalse(originalBatters.equals(
                app.dispatchCommand("OVERALL 1B")));

        assertFalse(originalPitchers.equals(
                app.dispatchCommand("POVERALL")));

        assertTrue(app.dispatchCommand("POVERALL")
                .contains("2*IP-ERA"));
    }

    // Check that a bad restore file does not erase draft picks.
    @Test
    public void badRestoreKeepsExistingDraft() throws Exception {
        FantasyDraft app = withMlbData();

        app.dispatchCommand("IDRAFT \"Diaz, Yandy\"");
        String originalTeam = app.dispatchCommand("TEAM A");

        Path file = files.newFile("invalid.fantasy.txt").toPath();

        Files.writeString(file,
                "ODRAFT \"Cole, G\" B\n"
                + "ODRAFT \"Cole, G\" C\n");

        String result = app.dispatchCommand(
                "RESTORE \"" + file + "\"");

        assertTrue(result.contains("Could not restore"));
        assertEquals(originalTeam, app.dispatchCommand("TEAM A"));
    }

    private static FantasyDraft withMlbData() {
        Database database = new Database();
        assertTrue(database.addtoPlayerStatsDBFile(new File("mlb_al_batter_stats_2023.txt")));
        assertTrue(database.addtoPlayerStatsDBFile(new File("mlb_al_pitching_stats_2023.txt")));
        assertTrue(database.populateDB());
        return FantasyDraft.fromDatabase(database);
    }

    private static String run(FantasyDraft app, String input) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        app.run(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(output, true, StandardCharsets.UTF_8));
        return output.toString(StandardCharsets.UTF_8);
    }
}
