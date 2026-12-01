package fantasy;

import java.io.File;
import java.io.InputStream;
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
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class FantasyDraft {
    private static final Pattern TOKEN = Pattern.compile("\\G\\s*(?:\"([^\"]*)\"|([^\\s\"]+))(?=\\s|$)");

    private static final int RANKING_LIMIT = 50;

    private final Map<String, BigDecimal> pitchers;
    private final Draft draft = new Draft();
    private final List<Player> availablePlayers = new ArrayList<>();
    private final Map<String, String> draftedTeams = new LinkedHashMap<>();
    private final Map<String, Function<List<String>, String>> draftCommands = new HashMap<>();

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
        app.registerDraftCommand("OVERALL", arguments -> arguments.size() > 1
                ? "Usage: OVERALL [position]"
                : MainMethod.formatOverall(arguments.isEmpty() ? "" : arguments.get(0),
                        catalog, database.getBattervaluation()));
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
                case "POVERALL" -> tokens.size() == 1 ? formatPitchers() : "Usage: POVERALL";
                case "TEAM" -> tokens.size() == 2 ? formatTeam(tokens.get(1)) : "Usage: TEAM <team>";
                case "STARS" -> tokens.size() == 2
                        ? formatRoster(tokens.get(1), true) : "Usage: STARS <team>";
                case "OVERALL", "IDRAFT", "ODRAFT" -> runDraftCommand(command, tokens);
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
        while (scanner.hasNextLine()) {
            String line = scanner.nextLine().strip();
            if (line.equalsIgnoreCase("QUIT")) {
                return;
            }
            String response = dispatchCommand(line);
            if (!response.isEmpty()) {
                output.println(response);
            }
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
