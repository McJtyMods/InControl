package mcjty.incontrol.events;

import com.google.gson.JsonElement;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Arrays;

record SoundAction(EffectTarget target, SoundEvent sound, SoundSource source, float volume, float pitch) {

    static SoundAction parse(JsonElement value) {
        ActionOptions options = ActionOptions.parse("sound", value, "id", "to", "at", "source", "volume", "pitch");
        String id = options.string("id");
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null || !BuiltInRegistries.SOUND_EVENT.containsKey(key)) {
            throw new IllegalArgumentException("Unknown sound '" + id + "'");
        }
        SoundSource source = SoundSource.MASTER;
        if (options.fields().has("source")) {
            String name = options.string("source");
            source = Arrays.stream(SoundSource.values()).filter(s -> s.getName().equals(name)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unknown sound source '" + name + "'"));
        }
        float volume = options.number("volume", 1);
        float pitch = options.number("pitch", 1);
        if (volume < 0 || pitch <= 0) {
            throw new IllegalArgumentException("Expected non-negative sound.volume and positive sound.pitch");
        }
        return new SoundAction(EffectTarget.parse(options), BuiltInRegistries.SOUND_EVENT.get(key), source, volume, pitch);
    }

    void send(ServerLevel level, Vec3 pos, @Nullable ServerPlayer recipient) {
        if (recipient == null) {
            level.playSound(null, pos.x, pos.y, pos.z, sound, source, volume, pitch);
            return;
        }
        double range = sound.getRange(volume);
        if (recipient.distanceToSqr(pos) < range * range) {
            recipient.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound),
                    source, pos.x, pos.y, pos.z, volume, pitch, recipient.getRandom().nextLong()));
        }
    }
}
