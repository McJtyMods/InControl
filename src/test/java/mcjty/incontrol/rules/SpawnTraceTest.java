package mcjty.incontrol.rules;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpawnTraceTest {

    private static final String SPAWN = "103, -40, 33 spawntype=natural incontrol=true";

    @Test
    void showsTheOriginalContextOnceAboveTheStagesAndTheirRules() {
        SpawnDebug.History history = new SpawnDebug.History();
        history.finalizeSpawn = new SpawnTrace(List.of(), SPAWN);
        SpawnRule first = rule(0, "\"firstjoin\":false");
        SpawnRule second = rule(1, "\"result\":\"default\"");
        history.join = new SpawnTrace(List.of(first, second), "103, -40, 33 spawntype=unknown");
        assertFalse(first.match(null, true, history.join));
        assertTrue(second.match(null, true, history.join));
        history.rejoin = new SpawnTrace(List.of(), "300, 65, 50 spawntype=unknown");
        history.loadedFromDisk = true;

        assertEquals(List.of(
                "minecraft:zombie " + SPAWN,
                "  position - no event recorded",
                "  finalize - no match",
                "  onjoin",
                "    #1 failed firstjoin=false (actual true)",
                "    #2 matched DEFAULT (stop)",
                "  onjoin (loaded from disk) - no match"
        ), history.report("minecraft:zombie"));
    }

    @Test
    void explainsNoMatchWithoutRunningLaterChecksOrRerollingOnInspection() {
        // Both rules would touch the null event if tracing evaluated past the first failure.
        SpawnRule first = rule(1, "\"firstjoin\":false,\"minheight\":100");
        SpawnRule random = rule(4, "\"minheight\":100,\"random\":0");
        List<SpawnRule> rules = List.of(first, random);
        SpawnTrace trace = new SpawnTrace(rules, SPAWN);
        assertFalse(first.match(null, true, trace));
        assertFalse(random.match(null, true, trace));

        List<String> report = describe(trace);
        assertEquals("  onjoin - no match", report.get(0));
        assertEquals("    #2 failed firstjoin=false (actual true)", report.get(1));
        assertTrue(report.get(2).startsWith("    #5 failed random=0 (actual "));
        assertEquals(report, describe(trace));
    }

    @Test
    void reportsOnlyEvaluatedRulesWithTheirOriginalFileNumbers() {
        // The first two entries were filtered out before the join event.
        SpawnRule first = rule(2, "\"result\":\"default\",\"continue\":true");
        SpawnRule stop = rule(3, "\"result\":\"allow\"");
        SpawnRule skipped = rule(5, "\"result\":\"deny\"");
        SpawnTrace trace = new SpawnTrace(List.of(first, stop, skipped), SPAWN);
        List<Integer> applied = new ArrayList<>();
        trace.evaluate(rule -> rule.match(null, true, trace), rule -> applied.add(rule.getIndex()));
        assertEquals(List.of(2, 3), applied);
        assertEquals(List.of(
                "  onjoin",
                "    #3 matched DEFAULT (continue)",
                "    #4 matched ALLOW (stop)"
        ), describe(trace));
    }

    @Test
    void aPassingCheckDoesNotSupplyTheValueForTheNextFailure() {
        SpawnRule rule = rule(7, "\"incontrol\":true,\"random\":1");
        List<SpawnRule> rules = List.of(rule);
        SpawnTrace trace = new SpawnTrace(rules, SPAWN);
        assertFalse(rule.match(null, true, trace));
        assertEquals("    #8 failed incontrol=true", describe(trace).get(1));
    }

    @Test
    void emptyStageReportsNoMatch() {
        SpawnTrace trace = new SpawnTrace(List.of(), SPAWN);
        assertEquals(List.of("  onjoin - no match"), describe(trace));
    }

    @Test
    void retainsTheLatestDenialOverallAndForEachDenyingRule() {
        SpawnDebug.LastFailures failures = new SpawnDebug.LastFailures();
        SpawnDebug.History first = new SpawnDebug.History();
        SpawnDebug.History second = new SpawnDebug.History();
        SpawnDebug.History third = new SpawnDebug.History();
        failures.record(3, first);
        failures.record(4, second);
        assertSame(second, failures.get(null));
        assertSame(first, failures.get(3));
        failures.record(3, third);
        assertSame(third, failures.get(null));
        assertSame(third, failures.get(3));
        assertSame(second, failures.get(4));
        assertNull(failures.get(1));
    }

    @Test
    void onlyTheLastMatchingPositionResultDeterminesTheDenial() {
        SpawnRule deny = rule(1, "position", "\"result\":\"deny\",\"continue\":true");
        SpawnRule allow = rule(2, "position", "\"result\":\"allow\"");
        assertEquals(0, evaluate(deny, allow).deniedBy());
        SpawnRule laterDeny = rule(3, "position", "\"result\":\"deny\"");
        SpawnDebug.History history = new SpawnDebug.History();
        history.position = evaluate(deny, laterDeny);
        assertEquals(List.of(
                "minecraft:zombie " + SPAWN,
                "  position - denied by #4",
                "    #2 matched DENY (continue)",
                "    #4 matched DENY (stop)"
        ), history.report("minecraft:zombie"));
    }

    @Test
    void aContinuedFinalizeOrJoinDenialCannotBeUndoneByLaterRules() {
        SpawnDebug.History history = new SpawnDebug.History();
        history.position = new SpawnTrace(List.of(), SPAWN);
        history.finalizeSpawn = evaluate(
                rule(2, "finalize", "\"result\":\"deny_with_actions\",\"continue\":true"),
                rule(4, "finalize", "\"result\":\"allow\""));
        assertEquals(List.of(
                "minecraft:zombie " + SPAWN,
                "  position - no match",
                "  finalize - denied by #3",
                "    #3 matched DENY_WITH_ACTIONS (continue)",
                "    #5 matched ALLOW (stop)"
        ), history.report("minecraft:zombie"));
        assertEquals(0, evaluate(rule(0, "finalize", "\"result\":\"allow\"")).deniedBy());
        SpawnTrace join = evaluate(rule(1, "\"result\":\"deny\",\"continue\":true"), rule(6, "\"result\":\"deny\""));
        assertEquals(2, join.deniedBy());
    }

    private static SpawnTrace evaluate(SpawnRule... rules) {
        SpawnTrace trace = new SpawnTrace(List.of(rules), SPAWN);
        trace.evaluate(rule -> rule.match(null, true, trace), rule -> {});
        return trace;
    }

    private static SpawnRule rule(int index, String conditions) {
        return rule(index, "onjoin", conditions);
    }

    private static SpawnRule rule(int index, String when, String conditions) {
        return SpawnRule.parse(JsonParser.parseString("{\"when\":\"" + when + "\"," + conditions + "}"), index);
    }

    private static List<String> describe(SpawnTrace trace) {
        List<String> lines = new ArrayList<>();
        trace.describe(lines, "onjoin");
        return lines;
    }
}
