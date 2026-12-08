package fantasy;

import java.io.File;
import java.io.InputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class FantasyDraft {
    private static final Pattern TOKEN = Pattern.compile("\\G\\s*(?:\"([^\"]*)\"|([^\\s\"]+))(?=\\s|$)");

    private static final int RANKING_LIMIT = 50;

    private static final String HELP = """
            OVERALL [position]
            POVERALL
            IDRAFT "playerName"
            ODRAFT "playerName" B|C|D
            TEAM A|B|C|D
            STARS A|B|C|D
            STATS "playerName"
            EVALFUN expression
            PEVALFUN expression
            WEIGHT position weight [...]
            SWEIGHT statistic weight [...]
            SAVE filename
            RESTORE filename
            QUIT
            HELP""";

    private final Map<String, Double> positionWeights = new LinkedHashMap<>();
    private Map<String, Double> statWeights = Map.of();
    private String nextTeam = "A";

    private final Map<String, BigDecimal> pitchers;
    private final Draft draft = new Draft();
    private final List<Player> availablePlayers = new ArrayList<>();
    private final Map<String, String> draftedTeams = new LinkedHashMap<>();
    private final Map<String, Function<List<String>, String>> draftCommands = new HashMap<>();

    // Start with batting average and innings pitched for rankings.
    private SimpleEvaluation battingEvaluation =
            new SimpleEvaluation("BA", Database.getBatterStats());

    private SimpleEvaluation pitchingEvaluation =
            new SimpleEvaluation("IP", Database.getPitcherStats());

    public FantasyDraft() {
        this(Map.of());
    }

    public FantasyDraft(Map<String, BigDecimal> pitchers) {
        this(pitchers, pitchers.keySet().stream().map(name -> new Player("P", name)).toList());
    }

    private FantasyDraft(Map<String, BigDecimal> pitchers, List<Player> catalog) {
        this.pitchers = Map.copyOf(pitchers);
        availablePlayers.addAll(catalog);

        // Connect Joseph's draft commands
        registerDraftCommand("IDRAFT",
                arguments -> handleDraftCommand(arguments, "A"));

        registerDraftCommand("ODRAFT",
                arguments -> handleDraftCommand(arguments, null));
    }

    static FantasyDraft fromDatabase(Database database) {
        Map<String, BigDecimal> pitcherInnings = new LinkedHashMap<>();
        List<Player> catalog = database.draftCatalog();
        for (Player player : catalog) {
            if (player.isPitcher()) {
                pitcherInnings.put(player.getName(), BigDecimal.valueOf(player.getStat("IP")));
            }
        }

        FantasyDraft app = new FantasyDraft(pitcherInnings, catalog);

        // Use the selected batting formula for rankings.
        app.registerDraftCommand("OVERALL",
                arguments -> arguments.size() > 1
                        ? "Usage: OVERALL [position]"
                        : app.showBatterRankings(
                                arguments.isEmpty() ? "" : arguments.get(0)));

        return app;
    }

    public void registerAvailablePlayer(Player player) {
        if (player == null || player.getName() == null
                || player.getPosition() == null) {
            throw new IllegalArgumentException("Invalid player.");
        }

        for (Player existing : availablePlayers) {
            if (existing.getName().equalsIgnoreCase(player.getName())) {
                return;
            }
        }

        availablePlayers.add(player);
    }

    private String handleDraftCommand(List<String> arguments,
                                      String defaultTeam) {
        boolean isIDraft = defaultTeam != null;

        if (arguments.size() != (isIDraft ? 1 : 2)) {
            return isIDraft
                    ? "Usage: IDRAFT \"playerName\""
                    : "Usage: ODRAFT \"playerName\" A|B|C|D";
        }

        String teamId = isIDraft
                ? defaultTeam
                : arguments.get(1);

        return draft.draftByName(
                arguments.get(0),
                teamId,
                availablePlayers,
                this::isRecordedPick,
                this::recordPick);
    }

    public List<String> parseCommand(String input) {
        Matcher matcher = TOKEN.matcher(input.strip());
        List<String> tokens = new ArrayList<>();
        int end = 0;
        while (matcher.find()) {
            tokens.add(matcher.group(1) != null ? matcher.group(1) : matcher.group(2));
            end = matcher.end();
        }
        if (end != input.strip().length()) {
            throw new IllegalArgumentException("Use matching quotes around multi-word arguments.");
        }
        return tokens;
    }

    /** Connects a teammate's implementation of OVERALL, IDRAFT, or ODRAFT. */
    public void registerDraftCommand(String command, Function<List<String>, String> handler) {
        draftCommands.put(command.toUpperCase(Locale.ROOT), handler);
    }

    /** Records a successful pick for TEAM and removes it from the available rankings. */
    public void recordPick(String playerName, String teamId) {
        if (isRecordedPick(playerName)) {
            throw new IllegalArgumentException(playerName + " is already drafted.");
        }
        draftedTeams.put(playerName, teamKey(teamId));
        String key = Draft.normalizeName(playerName);
        availablePlayers.stream()
                .filter(player -> Draft.normalizeName(player.getName()).equals(key))
                .forEach(player -> player.setDrafted(true));
    }

    private boolean isRecordedPick(String playerName) {
        String key = Draft.normalizeName(playerName);
        return draftedTeams.keySet().stream()
                .anyMatch(existing -> Draft.normalizeName(existing).equals(key));
    }

    public String dispatchCommand(String input) {
        try {
            List<String> tokens = parseCommand(input);
            if (tokens.isEmpty()) {
                return "";
            }
            String command = tokens.get(0).toUpperCase(Locale.ROOT);
            return switch (command) {
            	case "POVERALL" -> tokens.size() == 1 ? showPitcherRankings(): "Usage: POVERALL";
                case "TEAM" -> tokens.size() == 2 ? formatTeam(tokens.get(1)): "Usage: TEAM <team>";
                case "STARS" -> tokens.size() == 2
                        ? formatRoster(tokens.get(1), true) : "Usage: STARS <team>";
                case "OVERALL", "IDRAFT", "ODRAFT" -> runDraftCommand(command, tokens);
                // Show player stats or change the ranking formulas.
                case "STATS" -> tokens.size() == 2 ? showPlayerStats(tokens.get(1)): "Usage: STATS \"playerName\"";
                case "EVALFUN", "PEVALFUN" -> changeEvaluation(command,input.strip().substring(tokens.get(0).length()).strip());
                // Load a previously saved fantasy draft.
                case "RESTORE" -> tokens.size() == 2 ? restoreSavedDraft(tokens.get(1)): "Usage: RESTORE filename";
                case "SAVE" -> tokens.size() == 2 ? saveDraft(tokens.get(1)) : "Usage: SAVE filename";
                case "HELP" -> tokens.size() == 1 ? HELP : "Usage: HELP";
                case "WEIGHT" -> {
                    positionWeights.putAll(RankingWeights.parse(tokens.subList(1, tokens.size()),
                            Set.copyOf(Team.FIELD_POSITIONS), true));
                    yield "Position weights updated.";
                }
                case "SWEIGHT" -> {
                    statWeights = RankingWeights.parse(tokens.subList(1, tokens.size()),
                            Database.getBatterStats(), false);
                    yield "Hitter statistic weights updated.";
                }
                case "QUIT" -> tokens.size() == 1 ? "" : "Usage: QUIT";
                default -> "Unknown command: " + tokens.get(0);
            };
        } catch (IllegalArgumentException error) {
            return error.getMessage();
        }
    }

    private String runDraftCommand(String command, List<String> tokens) {
        Function<List<String>, String> handler = draftCommands.get(command);
        if (handler == null) {
            return command + " is not configured.";
        }
        return handler.apply(tokens.subList(1, tokens.size()));
    }

    public String formatTeam(String teamId) {
        return formatRoster(teamId, false);
    }

    private String formatRoster(String teamId, boolean inDraftOrder) {
        String team = teamKey(teamId);
        if (!Draft.VALID_TEAMS.contains(team)) {
            return "Invalid team. Use A, B, C, or D.";
        }

        Map<String, String> positions = draft.rosterPositions(team);
        List<String> picks = draftedTeams.entrySet().stream()
                .filter(pick -> pick.getValue().equals(team))
                .map(Map.Entry::getKey)
                .toList();

        // Custom handlers can record picks without a roster position.
        List<String> ordered = new ArrayList<>(inDraftOrder ? picks : positions.keySet());
        if (!inDraftOrder) {
            picks.stream().filter(name -> !positions.containsKey(name)).forEach(ordered::add);
        }
        String roster = ordered.stream()
                .map(name -> positions.containsKey(name) ? positions.get(name) + ": " + name : name)
                .collect(Collectors.joining("\n"));
        return "Team " + team + "\n" + (roster.isEmpty() ? "No players drafted." : roster);
    }

    private static String teamKey(String teamId) {
        if (teamId.isBlank()) {
            throw new IllegalArgumentException("Enter a team identifier.");
        }
        return teamId.strip().toUpperCase(Locale.ROOT);
    }

    private String formatPitchers() {
        if (draft.getPitcherCount("A") >= Team.MAX_PITCHERS) {
            return "Team A has already drafted five pitchers.";
        }
        String ranking = pitchers.entrySet().stream()
                .filter(pitcher -> !isRecordedPick(pitcher.getKey()))
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(RANKING_LIMIT)
                .map(pitcher -> pitcher.getKey() + "\t" + pitcher.getValue().toPlainString())
                .collect(Collectors.joining("\n"));
        return ranking.isEmpty() ? "No available pitchers." : "Pitcher\tIP\n" + ranking;
    }

    public void run(InputStream input, PrintStream output) {
        Scanner scanner = new Scanner(input);
        while (true) {
            output.print(nextTeam.equals("A") ? "Your turn: " : "Opponent " + nextTeam + "'s turn: ");
            output.flush();
            if (!scanner.hasNextLine()) {
                return;
            }
            String line = scanner.nextLine().strip();
            if (line.equalsIgnoreCase("QUIT")) {
                if (confirmQuit(scanner, output)) {
                    return;
                }
            } else {
                String response = dispatchConsoleCommand(line);
                if (!response.isEmpty()) {
                    output.println(response);
                }
            }
        }
    }

    private String dispatchConsoleCommand(String line) {
        List<String> tokens;
        try {
            tokens = parseCommand(line);
        } catch (IllegalArgumentException error) {
            return error.getMessage();
        }
        if (tokens.isEmpty()) {
            return "";
        }
        String command = tokens.get(0).toUpperCase(Locale.ROOT);
        if (command.equals("ODRAFT") && nextTeam.equals("A")) {
            return "It's your turn to draft";
        }
        if ((command.equals("IDRAFT") && !nextTeam.equals("A"))
                || (command.equals("ODRAFT") && tokens.size() == 3
                        && !nextTeam.equalsIgnoreCase(tokens.get(2)))) {
            return "It is " + nextTeam + "'s turn to draft, use ODRAFT to record";
        }
        int previousPicks = draftedTeams.size();
        String response = dispatchCommand(line);
        if ((command.equals("IDRAFT") || command.equals("ODRAFT"))
                && draftedTeams.size() > previousPicks) {
            nextTeam = nextTeam.equals("D") ? "A" : String.valueOf((char) (nextTeam.charAt(0) + 1));
        }
        return response;
    }

    private boolean confirmQuit(Scanner scanner, PrintStream output) {
        output.println("Would you like to save? (y/n)");
        while (scanner.hasNextLine()) {
            String answer = scanner.nextLine().strip();
            if (answer.equalsIgnoreCase("n") || answer.equalsIgnoreCase("no")) {
                return true;
            }
            if (answer.equalsIgnoreCase("y") || answer.equalsIgnoreCase("yes")) {
                output.println("Enter a filename:");
                if (!scanner.hasNextLine()) {
                    return true;
                }
                String filename = scanner.nextLine().strip();
                try {
                    writeDraft(filename);
                    output.println("Fantasy draft state saved to file.");
                    return true;
                } catch (IOException | IllegalArgumentException error) {
                    output.println("Could not save draft: " + error.getMessage());
                    return false;
                }
            }
            output.println("Please enter y or n.");
        }
        return true;
    }

    private String saveDraft(String filename) {
        try {
            writeDraft(filename);
            return "Fantasy draft state saved to file.";
        } catch (IOException error) {
            return "Could not save draft: " + error.getMessage();
        }
    }

    private void writeDraft(String filename) throws IOException {
        DraftRestore.write(filename, draftedTeams, battingEvaluation.getExpression(),
                pitchingEvaluation.getExpression(), nextTeam, positionWeights, statWeights);
    }

    // Show batting or pitching statistics for one player.
    private String showPlayerStats(String playerName) {

        List<Player> matches =
                draft.findMatchingPlayers(
                        playerName, availablePlayers);

        if (matches.isEmpty()) {
            return "Player not found: " + playerName;
        }

        if (matches.size() > 1) {
            return "More than one player matches: " + playerName;
        }

        Player player = matches.get(0);

        if (player.getPlayerstats() == null) {
            return "No statistics available for "
                    + player.getName();
        }

        // Show all available statistics for the player's position.
        String[] stats;
        if (player.isPitcher()) {
            stats = new String[] {
                    "G", "GS", "W", "L", "W-L%", "ERA", "IP", "H", "R", "ER",
                    "HR", "BB", "IBB", "SO", "SV", "WHIP", "FIP", "H9",
                    "HR9", "BB9", "SO9", "SO/W", "GF", "CG", "SHO", "HBP",
                    "BK", "WP", "BF", "ERA+", "RK", "AGE"
            };
        } else {
            stats = new String[] {
                    "BA", "OBP", "AB", "SLG", "HR", "SB", "G", "PA",
                    "R", "H", "2B", "3B", "RBI", "CS", "BB", "SO",
                    "OPS", "OPS+", "TB", "GDP", "HBP", "SH", "SF",
                    "IBB", "RK", "AGE"
            };
        }

        StringBuilder result =
                new StringBuilder("Player: " + player.getName());

        result.append("\nMLB team: ")
                .append(player.getTeam());

        result.append("\nPosition: ")
                .append(player.getPosition());

        for (String stat : stats) {
            result.append("\n")
                    .append(stat)
                    .append(": ")
                    .append(player.getStat(stat));
        }

        return result.toString();
    }


    // Save the evaluation formula for future rankings.
    private String changeEvaluation(
            String command, String expression) {

        if (command.equals("EVALFUN")) {
            battingEvaluation = new SimpleEvaluation(
                    expression, Database.getBatterStats());
            statWeights = Map.of();
        } else {
            pitchingEvaluation = new SimpleEvaluation(
                    expression, Database.getPitcherStats());
        }

        return "Eval has been changed to " + expression;
    }

    // Use the existing hitter ranking for single-stat formulas.
    private String showBatterRankings(String position) {

        String formula = battingEvaluation.getExpression();

        boolean usePositionWeights = position.isBlank() && !positionWeights.isEmpty();
        if (Database.getBatterStats().contains(formula) && statWeights.isEmpty()
                && !usePositionWeights) {
            return MainMethod.formatOverall(
                    position, availablePlayers, formula);
        }

        String requestedPosition =
                position.strip().toUpperCase(Locale.ROOT);

        if (!requestedPosition.isEmpty()
                && (requestedPosition.equals("P")
                || !Player.getValidPositionSet()
                        .contains(requestedPosition))) {
            return "Not a valid position";
        }

        List<Player> batters = new ArrayList<>();

        for (Player player : availablePlayers) {
            if (!player.isPitcher()
                    && !player.isDrafted()
                    && (requestedPosition.isEmpty()
                    || player.getPosition()
                            .equals(requestedPosition))) {
                batters.add(player);
            }
        }

        ToDoubleFunction<Player> score = player -> battingEvaluation.calculate(player, statWeights)
                * (usePositionWeights ? positionWeights.getOrDefault(player.getPosition(), 1.0) : 1.0);
        Comparator<Player> ordering = Comparator.comparingDouble(score);
        if (!formula.equals("RK") || !statWeights.isEmpty() || usePositionWeights) {
            ordering = ordering.reversed();
        }
        batters.sort(ordering.thenComparing(Player::getName));

        return formatEvaluatedPlayers(batters, score, null);
    }

    // Use the existing pitcher ranking when the formula is IP.
    private String showPitcherRankings() {
    	
        // Stop rankings when Team A has five pitchers.
        if (draft.getPitcherCount("A") >= Team.MAX_PITCHERS) {
            return "Team A has already drafted five pitchers.";
        }

        if (pitchingEvaluation.getExpression().equals("IP")) {
            return formatPitchers();
        }

        List<Player> pitchersToRank = new ArrayList<>();

        for (Player player : availablePlayers) {
            if (player.isPitcher() && !player.isDrafted()) {
                pitchersToRank.add(player);
            }
        }

        pitchersToRank.sort((first, second) -> Double.compare(
                pitchingEvaluation.calculate(second),
                pitchingEvaluation.calculate(first)));

        return formatEvaluatedPlayers(
                pitchersToRank, pitchingEvaluation::calculate, pitchingEvaluation.getExpression());
    }

    // Display players with their scores, up to the ranking limit.
    private String formatEvaluatedPlayers(
            List<Player> players,
            ToDoubleFunction<Player> score,
            String pitcherExpression) {
        boolean pitcherRanking = pitcherExpression != null;

        if (players.isEmpty()) {
            return pitcherRanking
                    ? "No available pitchers."
                    : "No available batters.";
        }

        StringBuilder result = new StringBuilder();

        if (pitcherRanking) {
            result.append("Pitcher\t")
                    .append(pitcherExpression)
                    .append("\n");
        }

        int count = 0;

        for (Player player : players) {
            if (count == RANKING_LIMIT) {
                break;
            }

            if (pitcherRanking) {
                result.append(player.getName())
                        .append("\t")
                        .append(String.format(
                                Locale.ROOT, "%.3f",
                                score.applyAsDouble(player)));
            } else {
                result.append(String.format(
                        Locale.ROOT,
                        "%-10s %10s  %10s %10.3f",
                        player.getName(),
                        player.getTeam(),
                        player.getPosition(),
                        score.applyAsDouble(player)));
            }

            result.append("\n");
            count++;
        }

        return result.toString().stripTrailing();
    }

    // Check the saved file before replacing current draft picks.
    private String restoreSavedDraft(String filename) {

        try {
            DraftRestore saved = DraftRestore.read(
                    filename, availablePlayers, this);

            draft.clearPicks();
            draftedTeams.clear();

            for (Player player : availablePlayers) {
                player.setDrafted(false);
            }

            for (Map.Entry<String, String> pick
                    : saved.getPicks().entrySet()) {

                Player player = draft.findMatchingPlayers(
                        pick.getKey(), availablePlayers).get(0);

                draft.draftPlayer(
                        player.getName(),
                        pick.getValue(),
                        player.getPosition());

                recordPick(player.getName(), pick.getValue());
            }

            battingEvaluation =
                    saved.getBattingEvaluation();

            pitchingEvaluation =
                    saved.getPitchingEvaluation();
            nextTeam = saved.getNextTeam();
            positionWeights.clear();
            positionWeights.putAll(saved.getPositionWeights());
            statWeights = saved.getStatWeights();

            return "Restored draft from " + filename;

        } catch (java.io.FileNotFoundException error) {
            return "Saved draft not found: " + filename;

        } catch (IllegalArgumentException error) {
            return "Could not restore draft: "
                    + error.getMessage();
        }
    }

    public static void main(String[] args) {
        Database database = new Database();
        if (!database.addtoPlayerStatsDBFile(new File("mlb_al_batter_stats_2023.txt"))
                || !database.addtoPlayerStatsDBFile(new File("mlb_al_pitching_stats_2023.txt"))
                || !database.populateDB()) {
            System.err.println("Could not load the player database. Run from the project folder.");
            return;
        }
        fromDatabase(database).run(System.in, System.out);
    }
}
