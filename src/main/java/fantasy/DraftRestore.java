package fantasy;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;

/** Reads saved draft picks from a .fantasy.txt file. */
class DraftRestore {

    private static final String FILE_EXTENSION = ".fantasy.txt";

    private final Map<String, String> picks =
            new LinkedHashMap<>();

    private SimpleEvaluation battingEvaluation =
            new SimpleEvaluation("BA", Database.getBatterStats());

    private SimpleEvaluation pitchingEvaluation =
            new SimpleEvaluation("IP", Database.getPitcherStats());

    private DraftRestore() {
    }

    // Read the file and check its contents before restoring picks.
    static DraftRestore read(
            String filename,
            List<Player> players,
            FantasyDraft commandParser)
            throws FileNotFoundException {

        String filePath = filename;

        if (!filePath.toLowerCase(Locale.ROOT)
                .endsWith(FILE_EXTENSION)) {
            filePath += FILE_EXTENSION;
        }

        DraftRestore saved = new DraftRestore();
        Draft draftCheck = new Draft();

        try (Scanner file = new Scanner(new File(filePath))) {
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

        if (command.equals("EVALFUN")) {
            battingEvaluation = new SimpleEvaluation(
                    line.substring(command.length()),
                    Database.getBatterStats());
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
