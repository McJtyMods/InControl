package mcjty.incontrol.rules;

import mcjty.incontrol.rules.support.ICResult;
import mcjty.incontrol.rules.support.SpawnWhen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** One actual pass through a spawn.json stage. Never retains the event, entity or world. */
public final class SpawnTrace {

    private final String context;

    // RulesManager replaces its filtered lists on phase changes. Keep the one the event used.
    private final List<SpawnRule> active;
    // One entry per evaluated rule in order. A null means that all its checks passed.
    private final List<Failure> failures = new ArrayList<>();
    private Object actual;
    private int deniedBy;

    // Keep only the original observation and a shared reference to the rule setting.
    // JSON formatting is deferred until the player requests the report.
    private record Failure(Supplier<String> condition, @Nullable Object actual) {

        String describe() {
            return actual == null ? condition.get() : condition.get() + " (actual " + actual + ")";
        }
    }

    SpawnTrace(List<SpawnRule> active, String context) {
        this.active = active;
        this.context = context;
    }

    String context() {
        return context;
    }

    int deniedBy() {
        return deniedBy;
    }

    /** Apply each match immediately so continued rules see its effects. */
    public void evaluate(Predicate<SpawnRule> matches, Consumer<SpawnRule> apply) {
        for (SpawnRule rule : active) {
            if (matches.test(rule)) {
                apply.accept(rule);
                // Position results replace one another. At finalize and onjoin the
                // first denial cancels the spawn even if later rules also match.
                if (rule.getWhen() == SpawnWhen.POSITION || deniedBy == 0) {
                    ICResult result = rule.getResult();
                    deniedBy = result == ICResult.DENY || result == ICResult.DENY_WITH_ACTIONS ? rule.getRuleNumber() : 0;
                }
                if (!rule.isDoContinue()) {
                    return;
                }
            }
        }
    }

    public void observed(@Nullable Object value) {
        actual = value;
    }

    public void failed(Supplier<String> condition) {
        failures.add(new Failure(condition, actual));
        actual = null;
    }

    public void matched() {
        failures.add(null);
        actual = null;
    }

    void describe(List<String> lines, String stage) {
        int header = lines.size();
        lines.add("  " + stage);
        boolean matched = false;
        // A stopping match can leave the rest of the active list unevaluated.
        for (int index = 0; index < failures.size(); index++) {
            SpawnRule rule = active.get(index);
            String label = "    #" + rule.getRuleNumber() + " ";
            Failure failure = failures.get(index);
            if (failure != null) {
                lines.add(label + "failed " + failure.describe());
            } else {
                matched = true;
                lines.add(label + "matched " + rule.getResult() + (rule.isDoContinue() ? " (continue)" : " (stop)"));
            }
        }
        if (deniedBy != 0) {
            lines.set(header, lines.get(header) + " - denied by #" + deniedBy);
        } else if (!matched) {
            lines.set(header, lines.get(header) + " - no match");
        }
    }
}
