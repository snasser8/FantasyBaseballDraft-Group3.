package fantasy;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;

/** Reads saved draft picks from a .fantasy.txt file. */
class DraftRestore {

    private static final String FILE_EXTENSION = ".fantasy.txt";

    private final Map<String, String> picks =
            new LinkedHashMap<>();

    private SimpleEvaluation battingEvaluation =
            new SimpleEvaluation("BA", Database.getBatterStats());

    private SimpleEvaluation pitchingEvaluation =
            new SimpleEvaluation("IP", Database.getPitcherStats());

    private final Map<String, Double> positionWeights = new LinkedHashMap<>();
    private Map<String, Double> statWeights = Map.of();
    private String nextTeam = "A";

    private DraftRestore() {
    }

    // Read the file and check its contents before restoring picks.
    static DraftRestore read(
            String filename,
            List<Player> players,
            FantasyDraft commandParser)
            throws FileNotFoundException {

        DraftRestore saved = new DraftRestore();
        Draft draftCheck = new Draft();

        try (Scanner file = new Scanner(new File(savePath(filename).toString()), StandardCharsets.UTF_8.name())) {
            while (file.hasNextLine()) {
                String line = file.nextLine().strip();

                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }

                saved.readLine(
                        line, players, draftCheck, commandParser);
            }
        }

        return saved;
    }

    // Read an evaluation formula or one saved draft pick.
    private void readLine(
            String line,
            List<Player> players,
            Draft draftCheck,
            FantasyDraft commandParser) {

        List<String> words = commandParser.parseCommand(line);

        if (words.isEmpty()) {
            return;
        }

        String command =
                words.get(0).toUpperCase(Locale.ROOT);

        switch (command) {
            case "TURN" -> {
                if (words.size() != 2 || !Draft.VALID_TEAMS.contains(words.get(1))) {
                    throw new IllegalArgumentException("Invalid saved draft turn.");
                }
                nextTeam = words.get(1);
                return;
            }
            case "WEIGHT" -> {
                positionWeights.putAll(RankingWeights.parse(
                        words.subList(1, words.size()), Set.copyOf(Team.FIELD_POSITIONS), true));
                return;
            }
            case "SWEIGHT" -> {
                statWeights = RankingWeights.parse(
                        words.subList(1, words.size()), Database.getBatterStats(), false);
                return;
            }
            default -> { }
        }

        if (command.equals("EVALFUN")) {
            battingEvaluation = new SimpleEvaluation(
                    line.substring(command.length()),
                    Database.getBatterStats());
            statWeights = Map.of();
            return;
        }

        if (command.equals("PEVALFUN")) {
            pitchingEvaluation = new SimpleEvaluation(
                    line.substring(command.length()),
                    Database.getPitcherStats());
            return;
        }

        boolean ownPick = command.equals("IDRAFT")
                && words.size() == 2;

        boolean otherPick = command.equals("ODRAFT")
                && words.size() == 3;

        if ((!ownPick && !otherPick)
                || !line.contains("\"")) {
            throw new IllegalArgumentException(
                    "Invalid saved draft line: " + line);
        }

        String teamId = ownPick ? "A" : words.get(2);
        int previousCount = picks.size();

        String result = draftCheck.draftByName(
                words.get(1), teamId, players, picks::put);

        if (picks.size() == previousCount) {
            throw new IllegalArgumentException(result);
        }
    }

    static void write(String filename, Map<String, String> picks,
                      String batting, String pitching, String nextTeam,
                      Map<String, Double> positionWeights, Map<String, Double> statWeights)
            throws IOException {
        Path target = savePath(filename).toAbsolutePath();
        List<String> lines = new ArrayList<>();
        lines.add("EVALFUN " + batting);
        lines.add("PEVALFUN " + pitching);
        lines.add("TURN " + nextTeam);
        appendWeights(lines, "WEIGHT", positionWeights);
        appendWeights(lines, "SWEIGHT", statWeights);
        picks.forEach((player, team) -> lines.add("ODRAFT \"" + player + "\" " + team));

        Path temporary = Files.createTempFile(target.getParent(), ".fantasy-", ".tmp");
        try {
            Files.write(temporary, lines, StandardCharsets.UTF_8);
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static void appendWeights(List<String> lines, String command,
                                      Map<String, Double> weights) {
        if (!weights.isEmpty()) {
            StringBuilder line = new StringBuilder(command);
            weights.forEach((name, weight) -> line.append(' ').append(name).append(' ').append(weight));
            lines.add(line.toString());
        }
    }

    private static Path savePath(String filename) {
        if (filename.isBlank()) {
            throw new IllegalArgumentException("Enter a draft filename.");
        }
        return Path.of(filename.toLowerCase(Locale.ROOT).endsWith(FILE_EXTENSION)
                ? filename : filename + FILE_EXTENSION);
    }

    Map<String, Double> getPositionWeights() {
        return Map.copyOf(positionWeights);
    }

    Map<String, Double> getStatWeights() {
        return Map.copyOf(statWeights);
    }

    String getNextTeam() {
        return nextTeam;
    }

    // Return the draft picks found in the file.
    Map<String, String> getPicks() {
        return picks;
    }

    // Return the saved batting evaluation formula.
    SimpleEvaluation getBattingEvaluation() {
        return battingEvaluation;
    }

    // Return the saved pitching evaluation formula.
    SimpleEvaluation getPitchingEvaluation() {
        return pitchingEvaluation;
    }
}
