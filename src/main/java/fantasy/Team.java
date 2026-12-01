package fantasy;

import java.util.*;

/** A fantasy team with eight fielders and up to five pitchers. */
public class Team {
    private static final List<String> FIELD_POSITIONS = List.of(
            "C", "1B", "2B", "3B", "SS", "LF", "CF", "RF");
    static final int MAX_PITCHERS = 5;

    private final Map<String, String> fielders = new LinkedHashMap<>();
    private final List<String> pitchers = new ArrayList<>();

    // Adds a player only when the roster has room.
    public boolean addPlayer(String playerName, String position) {
        if (playerName == null || playerName.isBlank() || position == null) {
            return false;
        }
        String rosterPosition = position.strip().toUpperCase(Locale.ROOT);
        if (containsPlayer(playerName)) {
            return false;
        }
        if (rosterPosition.equals("P")) {
            if (pitchers.size() == MAX_PITCHERS) {
                return false;
            }
            pitchers.add(playerName.strip());
            return true;
        }
        if (!FIELD_POSITIONS.contains(rosterPosition) || fielders.containsKey(rosterPosition)) {
            return false;
        }
        fielders.put(rosterPosition, playerName.strip());
        return true;
    }

    // Shows fielders in position order, followed by pitchers in draft order.
    public String getRoster() {
        return String.join("\n", rosterPositions().entrySet().stream()
                .map(pick -> pick.getValue() + ": " + pick.getKey())
                .toList());
    }

    Map<String, String> rosterPositions() {
        Map<String, String> positions = new LinkedHashMap<>();
        for (String position : FIELD_POSITIONS) {
            if (fielders.containsKey(position)) {
                positions.put(fielders.get(position), position);
            }
        }
        for (int i = 0; i < pitchers.size(); i++) {
            positions.put(pitchers.get(i), "P" + (i + 1));
        }
        return positions;
    }

    public int getPitcherCount() {
        return pitchers.size();
    }

    private boolean containsPlayer(String playerName) {
        String requestedName = Draft.normalizeName(playerName);
        for (String existingName : fielders.values()) {
            if (Draft.normalizeName(existingName).equals(requestedName)) {
                return true;
            }
        }
        for (String existingName : pitchers) {
            if (Draft.normalizeName(existingName).equals(requestedName)) {
                return true;
            }
        }
        return false;
    }
}
