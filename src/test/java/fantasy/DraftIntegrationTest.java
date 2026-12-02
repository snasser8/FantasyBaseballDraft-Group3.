
package fantasy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import org.junit.Test;

/** Tests IDRAFT, ODRAFT, duplicate picks, and roster integration. */
public class DraftIntegrationTest {

    @Test
    public void starsUsesPickOrderAndTeamUsesPositionOrderWithRealPlayers() {
        Database database = new Database();
        assertTrue(database.addtoPlayerStatsDBFile(new File("mlb_al_batter_stats_2023.txt")));
        assertTrue(database.addtoPlayerStatsDBFile(new File("mlb_al_pitching_stats_2023.txt")));
        assertTrue(database.populateDB());
        FantasyDraft app = FantasyDraft.fromDatabase(database);

        assertEquals("Team A\nNo players drafted.", app.dispatchCommand("sTaRs a"));
        assertTrue(app.dispatchCommand("iDrAfT \"Cole, G\"").contains("team A"));
        assertTrue(app.dispatchCommand("oDrAfT \"Diaz, Yandy\" a").contains("team A"));
        assertTrue(app.dispatchCommand("oDrAfT \"Bassitt, C\" b").contains("team B"));
        assertTrue(app.dispatchCommand("iDrAfT \"Civale, A\"").contains("team A"));
        assertTrue(app.dispatchCommand("oDrAfT \"Cole, G\" b").contains("already drafted"));

        assertEquals("Team A\nP1: Gerrit Cole\n1B: Yandy Díaz\nP2: Aaron Civale",
                app.dispatchCommand("sTaRs a"));
        assertEquals("Team A\n1B: Yandy Díaz\nP1: Gerrit Cole\nP2: Aaron Civale",
                app.dispatchCommand("tEaM a"));
        assertEquals("Team B\nP1: Chris Bassitt", app.dispatchCommand("STARS B"));
        assertEquals("Usage: STARS <team>", app.dispatchCommand("STARS"));
        assertEquals("Usage: STARS <team>", app.dispatchCommand("STARS A B"));
        assertEquals("Invalid team. Use A, B, C, or D.", app.dispatchCommand("STARS Z"));

        String available = app.dispatchCommand("pOvErAlL");
        assertEquals(51, available.lines().count());
        assertFalse(available.contains("Gerrit Cole"));
        assertFalse(available.contains("Chris Bassitt"));
        assertFalse(available.contains("Aaron Civale"));

        assertTrue(app.dispatchCommand("IDRAFT \"Castillo, L\"").contains("team A"));
        assertTrue(app.dispatchCommand("IDRAFT \"Gausman, K\"").contains("team A"));
        assertTrue(app.dispatchCommand("IDRAFT \"Eflin, Z\"").contains("team A"));
        assertEquals("Team A has already drafted five pitchers.", app.dispatchCommand("pOvErAlL"));
    }

    @Test
    public void realDatabasePicksUpdateBothRankingsAndRosters() {
        Database database = new Database();
        assertTrue(database.addtoPlayerStatsDBFile(new File("mlb_al_batter_stats_2023.txt")));
        assertTrue(database.addtoPlayerStatsDBFile(new File("mlb_al_pitching_stats_2023.txt")));
        assertTrue(database.populateDB());
        assertEquals(165, database.getBatters().size());
        assertEquals(200, database.getPitchers().size());
        FantasyDraft app = FantasyDraft.fromDatabase(database);

        String batters = app.dispatchCommand("OVERALL");
        String pitchers = app.dispatchCommand("POVERALL");
        assertEquals(50, batters.lines().count());
        assertEquals(51, pitchers.lines().count()); // Includes the header.
        assertTrue(app.dispatchCommand("OVERALL 1b").contains("Yandy Díaz"));
        assertTrue(batters.contains("Yandy Díaz"));
        assertTrue(pitchers.contains("Gerrit Cole"));
        assertEquals(1, pitchers.lines().filter(row -> row.startsWith("Aaron Civale")).count());
        assertTrue(pitchers.contains("Aaron Civale\t122.1"));

        assertTrue(app.dispatchCommand("IDRAFT \"Diaz, Y\"").contains("Ambiguous"));
        assertTrue(app.dispatchCommand("IDRAFT \"Diaz, Yandy\"").contains("team A"));
        assertTrue(app.dispatchCommand("ODRAFT \"Cole, G\" B").contains("team B"));
        assertTrue(app.dispatchCommand("ODRAFT \"Civale, A\" C").contains("team C"));
        assertTrue(app.dispatchCommand("IDRAFT \"Gerrit Cole\"").contains("already drafted"));
        assertTrue(app.dispatchCommand("TEAM A").contains("Yandy Díaz"));
        assertTrue(app.dispatchCommand("TEAM B").contains("Gerrit Cole"));
        assertFalse(app.dispatchCommand("OVERALL").contains("Yandy Díaz"));
        assertFalse(app.dispatchCommand("OVERALL 1B").contains("Yandy Díaz"));
        assertFalse(app.dispatchCommand("POVERALL").contains("Gerrit Cole"));
        assertFalse(app.dispatchCommand("POVERALL").contains("Aaron Civale"));
        assertEquals(50, app.dispatchCommand("OVERALL").lines().count());
        assertEquals(51, app.dispatchCommand("POVERALL").lines().count());
    }

    @Test
    public void commandLoopRunsBothDraftCommands() {
        FantasyDraft application = new FantasyDraft(Map.of(
                "Cole, Gerrit", new BigDecimal("209.0")));

        application.registerAvailablePlayer(
                new Player("RF", "Judge, Aaron"));

        String commands = "IDRAFT \"Judge, A\"\n"
                + "ODRAFT \"Cole, G\" B\n"
                + "TEAM A\nTEAM B\nPOVERALL\nQUIT\n";

        ByteArrayOutputStream capturedOutput =
                new ByteArrayOutputStream();

        application.run(
                new ByteArrayInputStream(
                        commands.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(capturedOutput));

        String output =
                capturedOutput.toString(StandardCharsets.UTF_8);

        assertTrue(output.contains("Judge, Aaron"));
        assertTrue(output.contains("Cole, Gerrit"));
        assertTrue(output.contains("No available pitchers."));
    }

    @Test
    public void idraftUpdatesTeamA() {
        FantasyDraft application = new FantasyDraft();

        application.registerAvailablePlayer(
                new Player("RF", "Judge, Aaron"));

        assertTrue(application.dispatchCommand(
                "idraft \"judge, a\"").contains("team A"));

        assertTrue(application.dispatchCommand(
                "TEAM A").contains("Judge, Aaron"));

        assertEquals("Team B\nNo players drafted.",
                application.dispatchCommand("TEAM B"));
    }

    @Test
    public void odraftUpdatesOpponentAndRejectsDuplicatePick() {
        FantasyDraft application = new FantasyDraft();

        application.registerAvailablePlayer(
                new Player("RF", "Judge, Aaron"));

        assertTrue(application.dispatchCommand(
                "ODRAFT \"Judge\" B").contains("team B"));

        assertTrue(application.dispatchCommand(
                "IDRAFT \"Judge, Aaron\"")
                .contains("already drafted"));

        assertTrue(application.dispatchCommand(
                "TEAM B").contains("Judge, Aaron"));

        assertFalse(application.dispatchCommand(
                "TEAM A").contains("Judge, Aaron"));
    }

    @Test
    public void draftedPitcherIsRemovedFromRanking() {
        FantasyDraft application = new FantasyDraft(Map.of(
                "Cole, Gerrit", new BigDecimal("209.0"),
                "Gausman, Kevin", new BigDecimal("185.0")));

        assertTrue(application.dispatchCommand(
                "POVERALL").contains("Cole, Gerrit"));

        assertTrue(application.dispatchCommand(
                "ODRAFT \"Cole, G\" C").contains("team C"));

        assertTrue(application.dispatchCommand(
                "TEAM C").contains("Cole, Gerrit"));

        assertFalse(application.dispatchCommand(
                "POVERALL").contains("Cole, Gerrit"));

        assertTrue(application.dispatchCommand(
                "POVERALL").contains("Gausman, Kevin"));
    }

    @Test
    public void ambiguousNamesAndUnknownPlayersDoNotDraft() {
        FantasyDraft application = new FantasyDraft();

        application.registerAvailablePlayer(
                new Player("RF", "Martinez, Jose"));

        application.registerAvailablePlayer(
                new Player("1B", "Martinez, Jairo"));

        assertTrue(application.dispatchCommand(
                "IDRAFT \"Martinez\"").contains("Ambiguous"));

        assertTrue(application.dispatchCommand(
                "IDRAFT \"Unknown\"").contains("No player found"));

        assertEquals("Team A\nNo players drafted.",
                application.dispatchCommand("TEAM A"));

        assertTrue(application.dispatchCommand(
                "IDRAFT \"Martinez, Jos\"").contains("team A"));
    }

    @Test
    public void occupiedSlotAndInvalidCommandsAreRejected() {
        FantasyDraft application = new FantasyDraft();

        application.registerAvailablePlayer(
                new Player("RF", "Judge, Aaron"));

        application.registerAvailablePlayer(
                new Player("RF", "Tucker, Kyle"));

        assertTrue(application.dispatchCommand(
                "IDRAFT \"Judge\"").contains("team A"));

        assertTrue(application.dispatchCommand(
                "IDRAFT \"Tucker\"").contains("roster slot"));

        assertTrue(application.dispatchCommand(
                "ODRAFT \"Tucker\" Z").contains("Invalid team"));

        assertTrue(application.dispatchCommand(
                "IDRAFT").contains("Usage"));

        assertEquals("Team B\nNo players drafted.",
                application.dispatchCommand("TEAM B"));
    }

    @Test
    public void matchesAccentedNamesAndPreventsDuplicatePicks() {
        FantasyDraft application = new FantasyDraft();

        application.registerAvailablePlayer(
                new Player("SS", "Báez*, Javier"));

        assertTrue(application.dispatchCommand(
                "IDRAFT \"Baez, J\"").contains("team A"));

        assertTrue(application.dispatchCommand(
                "ODRAFT \"Báez, Javier\" D")
                .contains("already drafted"));

        assertTrue(application.dispatchCommand(
                "TEAM A").contains("Javier"));
    }

    @Test
    public void recordedPicksAppearInTeamDisplay() {
        FantasyDraft application = new FantasyDraft();

        application.recordPick("Judge, Aaron", "B");

        assertTrue(application.dispatchCommand(
                "TEAM B").contains("Judge, Aaron"));

        assertFalse(application.dispatchCommand(
                "TEAM A").contains("Judge, Aaron"));
    }

    @Test
    public void matchesFirstLastNamesAndSuffixes() {
        FantasyDraft application = new FantasyDraft();

        application.registerAvailablePlayer(
                new Player("RF", "Aaron Judge"));

        application.registerAvailablePlayer(
                new Player("CF", "Luis Robert Jr."));

        assertTrue(application.dispatchCommand(
                "IDRAFT \"Judge, A\"").contains("team A"));

        assertTrue(application.dispatchCommand(
                "ODRAFT \"Robert Jr, L\" B").contains("team B"));
    }

    @Test
    public void pitchersAreNumberedInDraftOrderAndCappedAtFive() {
        Draft draft = new Draft();

        for (int number = 1; number <= 5; number++) {
            assertTrue(draft.draftPlayer(
                    "Pitcher " + number, "A", "P"));
        }

        assertFalse(draft.draftPlayer(
                "Sixth Pitcher", "A", "P"));

        assertTrue(draft.getRoster("A")
                .contains("P5: Pitcher 5"));

        assertFalse(draft.isDrafted("Sixth Pitcher"));
    }
}
