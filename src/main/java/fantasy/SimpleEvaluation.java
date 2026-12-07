package fantasy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringTokenizer;

/** Calculates player scores using batting or pitching statistics. */
class SimpleEvaluation {

    private final String expression;
    private final Set<String> allowedStats;
    private final List<String> parts = new ArrayList<>();

    // Check the formula and separate its parts.
    SimpleEvaluation(String formula, Set<String> validStats) {
        if (formula == null || formula.isBlank()) {
            throw new IllegalArgumentException(
                    "Enter an evaluation formula.");
        }

        expression = formula.toUpperCase(Locale.ROOT)
                .replaceAll("\\s+", "");
        allowedStats = validStats;

        StringTokenizer tokens =
                new StringTokenizer(expression, "+-*/", true);

        while (tokens.hasMoreTokens()) {
            parts.add(tokens.nextToken());
        }

        if (parts.isEmpty() || parts.size() % 2 == 0) {
            throw new IllegalArgumentException(
                    "Invalid evaluation formula.");
        }

        for (int index = 0; index < parts.size(); index++) {
            String part = parts.get(index);

            if (index % 2 == 1) {
                if (!part.equals("+") && !part.equals("-")
                        && !part.equals("*") && !part.equals("/")) {
                    throw new IllegalArgumentException(
                            "Invalid operator: " + part);
                }
            } else if (!allowedStats.contains(part)) {
                try {
                    Double.parseDouble(part);
                } catch (NumberFormatException error) {
                    throw new IllegalArgumentException(
                            "Unknown statistic: " + part);
                }
            }
        }
    }

    // Get the formula being used for rankings.
    String getExpression() {
        return expression;
    }

    // Calculate the ranking score for one player.
    double calculate(Player player) {
        return calculate(player, Map.of());
    }

    double calculate(Player player, Map<String, Double> weights) {
        List<Double> numbers = new ArrayList<>();
        List<String> operators = new ArrayList<>();

        for (int index = 0; index < parts.size(); index++) {
            String part = parts.get(index);

            if (index % 2 == 1) {
                operators.add(part);
            } else if (allowedStats.contains(part)) {
                String stat = part.equals("AVG") ? "BA" : part;
                numbers.add(player.getStat(part) * weights.getOrDefault(stat, 1.0));
            } else {
                numbers.add(Double.parseDouble(part));
            }
        }

        multiplyAndDivide(numbers, operators);

        double total = addAndSubtract(numbers, operators);

        if (!Double.isFinite(total)) {
            throw new IllegalArgumentException(
                    "Evaluation result is not a valid number.");
        }

        return total;
    }

    // Calculate multiplication and division first.
    private void multiplyAndDivide(
            List<Double> numbers, List<String> operators) {

        int index = 0;

        while (index < operators.size()) {
            String operator = operators.get(index);

            if (operator.equals("*") || operator.equals("/")) {
                double first = numbers.get(index);
                double second = numbers.get(index + 1);

                if (operator.equals("/") && second == 0) {
                    throw new IllegalArgumentException(
                            "Cannot divide by zero.");
                }

                double answer;

                if (operator.equals("*")) {
                    answer = first * second;
                } else {
                    answer = first / second;
                }

                numbers.set(index, answer);
                numbers.remove(index + 1);
                operators.remove(index);
            } else {
                index++;
            }
        }
    }

    // Add and subtract the remaining numbers.
    private double addAndSubtract(
            List<Double> numbers, List<String> operators) {

        double total = numbers.get(0);

        for (int index = 0; index < operators.size(); index++) {
            if (operators.get(index).equals("+")) {
                total += numbers.get(index + 1);
            } else {
                total -= numbers.get(index + 1);
            }
        }

        return total;
    }
}
