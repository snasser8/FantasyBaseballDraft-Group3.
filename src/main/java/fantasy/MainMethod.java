package fantasy;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public class MainMethod {
    public static void main(String[] args) {
        FantasyDraft.main(args);
    }

    public static void Overall(String playerPosition, Database data, String evalType) {
        String result = formatOverall(playerPosition, data.draftCatalog(), evalType);
        if (!result.isEmpty()) {
            System.out.println(result);
        }
    }

    static String formatOverall(String playerPosition, List<Player> catalog, String evalType) {
        String position = playerPosition.strip().toUpperCase(Locale.ROOT);
        String stat = evalType.strip().toUpperCase(Locale.ROOT);
        if (!Database.getBatterStats().contains(stat)) {
            return "Invalid batter stat: " + evalType;
        }
        if (!position.isEmpty()
                && (position.equals("P") || !Player.getValidPositionSet().contains(position))) {
            return "Not a valid position";
        }

        Comparator<Player> byStat = Comparator.comparingDouble(player -> player.getStat(stat));
        if (!stat.equals("RK")) {
            byStat = byStat.reversed();
        }
        String ranking = catalog.stream()
                .filter(player -> !player.isPitcher() && !player.isDrafted())
                .filter(player -> position.isEmpty() || player.getPosition().equals(position))
                .sorted(byStat.thenComparing(Player::getName))
                .limit(50)
                .map(player -> String.format(Locale.ROOT, "%-10s %10s  %10s %10.3f",
                        player.getName(), player.getTeam(), player.getPosition(), player.getStat(stat)))
                .collect(Collectors.joining("\n"));
        return ranking.isEmpty() ? "No available batters." : ranking;
    }
}
