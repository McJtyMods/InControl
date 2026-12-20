package mcjty.incontrol.events;

import com.google.gson.JsonParser;
import mcjty.incontrol.data.DataStorage;
import net.minecraft.SharedConstants;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.Bootstrap;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class EventActionsTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @CsvSource({
            "0, 0", "7, 7", "10, 10", "123, 123", "010, 10",
            "60-1, 59", "10+2*3, 36", "+10, 17", "-2, 5", "*2-1, 13", "*0+10, 10"
    })
    void numberAndChangeNumberApplyTheFullExpression(String expression, int expected) {
        EventsRule event = rule("""
                "number":{"name":"bounties","value":"%s"}
                """.formatted(expression));
        NumberAction change = NumberAction.createUnnamed(expression);

        assertNotNull(event.getNumberAction());
        assertNotNull(change);
        assertEquals(expected, event.getNumberAction().perform(7));
        assertEquals(expected, change.perform(7));
    }

    @Test
    void shorthandKeepsMessagesPrivateAndEffectsAtTheEvent() {
        EventsRule rule = rule("""
                "message":"Day {day}, remaining {number:remaining}",
                "sound":"minecraft:block.bell.use",
                "particle":"minecraft:flame"
                """);
        MessageAction message = rule.getMessageAction();
        assertSame(ActionAudience.ACTOR, message.audience());
        message.audience().forEach(null, null, player -> fail("No actor available"));
        DataStorage data = new DataStorage();
        data.setDaycounter(12);
        assertEquals("Day 12, remaining 0", message.component(data, null).getString());
        data.setNumber("remaining", 4);
        assertEquals("Day 12, remaining 4", message.component(data, null).getString());

        SoundAction sound = rule.getSoundAction();
        assertSame(SoundEvents.BELL_BLOCK, sound.sound());
        assertEquals(SoundSource.MASTER, sound.source());
        assertEquals(EffectTarget.Location.ORIGIN, sound.target().at());
        ParticleAction particle = rule.getParticleAction();
        assertSame(ParticleTypes.FLAME, particle.particle());
        assertEquals(sound.target(), particle.target());
        assertEquals(1, particle.count());
        assertEquals(Vec3.ZERO, particle.spread());
    }

    @Test
    void keepsTranslationAndExpandsArgumentsAtDelivery() {
        MessageAction message = rule("""
                "message":{"to":"all","translate":"test.bounty","with":["{number:remaining}","{day}"],"actionbar":true}
                """).getMessageAction();
        DataStorage data = new DataStorage();
        data.setNumber("remaining", 3);
        data.setDaycounter(5);
        var contents = assertInstanceOf(TranslatableContents.class, message.component(data, null).getContents());
        assertEquals("test.bounty", contents.getKey());
        assertArrayEquals(new String[]{"3", "5"}, contents.getArgs());
        assertTrue(message.actionbar());
    }

    @Test
    void explicitAudienceAndLocationAreIndependent() {
        EventsRule rule = rule("""
                "sound":{"to":"actor","id":"minecraft:block.bell.use","source":"block","pitch":1.5},
                "particle":{"to":"actor","at":"origin","id":"minecraft:dust{color:[1.0,0.0,0.0],scale:1.0}",
                            "count":5,"spread":0.5,"offset":[0,1,0],"speed":0.25}
                """);
        assertEquals(EffectTarget.Location.RECIPIENT, rule.getSoundAction().target().at());
        assertEquals(SoundSource.BLOCKS, rule.getSoundAction().source());
        assertEquals(1.5f, rule.getSoundAction().pitch());
        ParticleAction particle = rule.getParticleAction();
        assertSame(ParticleTypes.DUST, particle.particle().getType());
        assertSame(ActionAudience.ACTOR, particle.target().audience());
        assertEquals(EffectTarget.Location.ORIGIN, particle.target().at());
        assertEquals(new Vec3(0, 1, 0), particle.offset());
        assertEquals(new Vec3(0.5, 0.5, 0.5), particle.spread());
        assertEquals(5, particle.count());
        assertEquals(0.25f, particle.speed());
    }

    @Test
    void rejectsAmbiguousMessagesAndUnknownAudiences() {
        assertThrows(IllegalArgumentException.class, () -> rule("\"message\":{\"text\":\"hi\",\"translate\":\"hello\"}"));
        assertThrows(IllegalArgumentException.class, () -> rule("\"message\":{\"text\":\"hi\",\"with\":[]}"));
        assertThrows(IllegalArgumentException.class, () -> rule("\"message\":{\"text\":\"hi\",\"to\":\"nearset\"}"));
        assertThrows(IllegalArgumentException.class, () -> rule("\"message\":{\"text\":\"hi\",\"to\":\"area:missing\"}"));
        assertThrows(IllegalArgumentException.class, () -> rule("\"message\":{\"text\":\"hi\",\"actionbar\":\"true\"}"));
    }

    @Test
    void rejectsInvalidEffectsAtLoadTime() {
        assertThrows(IllegalArgumentException.class, () -> rule("\"sound\":\"test:missing\""));
        assertThrows(IllegalArgumentException.class, () -> rule("\"sound\":{\"id\":\"block.bell.use\",\"pitch\":-1}"));
        assertThrows(IllegalArgumentException.class, () -> rule("\"sound\":{\"id\":\"block.bell.use\",\"at\":\"recipient\"}"));
        assertThrows(IllegalArgumentException.class, () -> rule("\"particle\":\"test:missing\""));
        assertThrows(IllegalArgumentException.class, () -> rule("\"particle\":\"minecraft:dust\""));
        assertThrows(IllegalArgumentException.class, () -> rule("\"particle\":\"minecraft:flame extra\""));
        assertThrows(IllegalArgumentException.class, () -> rule("\"particle\":{\"id\":\"flame\",\"count\":1.5}"));
        assertThrows(IllegalArgumentException.class, () -> rule("\"particle\":{\"id\":\"flame\",\"count\":9999999}"));
        assertThrows(IllegalArgumentException.class, () -> rule("\"particle\":{\"id\":\"flame\",\"speed\":1e80}"));
        assertThrows(IllegalArgumentException.class, () -> rule("\"particle\":{\"id\":\"flame\",\"spread\":[1,2]}"));
        assertThrows(IllegalArgumentException.class, () -> rule("\"particle\":{\"id\":\"flame\",\"too\":\"actor\"}"));
    }

    private static EventsRule rule(String actions) {
        EventsRule.Builder builder = EventsRule.create();
        EventsRule.parse(JsonParser.parseString("{" + actions + ",\"on\":\"day_started\"}").getAsJsonObject(), builder);
        return builder.build();
    }
}
