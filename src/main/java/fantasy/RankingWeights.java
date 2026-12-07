package fantasy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class RankingWeights {
    private RankingWeights() {
    }

    static Map<String, Double> parse(List<String> pairs, Set<String> allowed, boolean nonzero) {
        if (pairs.isEmpty() || pairs.size() % 2 != 0) {
            throw new IllegalArgumentException("Enter one or more name and weight pairs.");
        }
        Map<String, Double> weights = new LinkedHashMap<>();
        for (int i = 0; i < pairs.size(); i += 2) {
            String name = pairs.get(i).toUpperCase(Locale.ROOT);
            if (!allowed.contains(name)) {
                throw new IllegalArgumentException("Unknown position or statistic: " + name);
            }
            String value = pairs.get(i + 1);
            double weight;
            try {
                weight = Double.parseDouble(value);
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException("Invalid weight: " + value);
            }
            if (!Double.isFinite(weight) || (nonzero && weight == 0)) {
                throw new IllegalArgumentException("Invalid weight: " + value);
            }
            weights.put(!nonzero && name.equals("AVG") ? "BA" : name, weight);
        }
        return weights;
    }
}
