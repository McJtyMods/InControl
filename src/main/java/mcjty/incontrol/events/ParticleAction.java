package mcjty.incontrol.events;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.ParseContext;
import net.minecraft.commands.arguments.ParticleArgument;
import net.minecraft.commands.arguments.ValidationWrapper;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import javax.annotation.Nullable;

record ParticleAction(EffectTarget target, ParticleOptions particle, int count, Vec3 offset, Vec3 spread, float speed) {

    private static final int MAX_COUNT = 4096;

    static ParticleAction parse(JsonElement value) {
        ActionOptions options = ActionOptions.parse("particle", value, "id", "to", "at", "offset", "spread", "speed", "count");
        String id = options.string("id");
        StringReader reader = new StringReader(id);
        ParticleOptions particle;
        try {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            var registries = server == null ? RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY) : server.registryAccess();
            var features = server == null ? FeatureFlags.DEFAULT_FLAGS : server.getWorldData().enabledFeatures();
            ParseContext context = new ParseContext.Simple(PermissionSet.NO_PERMISSIONS, registries, features, ValidationWrapper.Provider.IMMEDIATE);
            particle = ParticleArgument.INSTANCE.parse(reader, context);
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException("Invalid particle '" + id + "'. " + e.getMessage(), e);
        }
        reader.skipWhitespace();
        if (reader.canRead()) {
            throw new IllegalArgumentException("Unexpected arguments for particle '" + id + "'");
        }
        int count = 1;
        JsonElement amount = options.fields().get("count");
        if (amount != null) {
            if (!amount.isJsonPrimitive() || !amount.getAsJsonPrimitive().isNumber()
                    || !amount.getAsString().matches("[0-9]+") || amount.getAsDouble() < 1 || amount.getAsDouble() > MAX_COUNT) {
                throw new IllegalArgumentException("Expected an integer between 1 and " + MAX_COUNT + " for particle.count");
            }
            count = amount.getAsInt();
        }
        Vec3 offset = vector(options, "offset");
        Vec3 spread = vector(options, "spread");
        float speed = options.number("speed", 0);
        if (spread.x < 0 || spread.y < 0 || spread.z < 0 || speed < 0) {
            throw new IllegalArgumentException("Expected non-negative particle.spread and particle.speed");
        }
        return new ParticleAction(EffectTarget.parse(options), particle, count, offset, spread, speed);
    }

    private static Vec3 vector(ActionOptions options, String key) {
        JsonElement value = options.fields().get(key);
        if (value == null) {
            return Vec3.ZERO;
        }
        if (key.equals("spread") && value.isJsonPrimitive()) {
            float spread = options.number(key, value);
            return new Vec3(spread, spread, spread);
        }
        if (!value.isJsonArray() || value.getAsJsonArray().size() != 3) {
            throw new IllegalArgumentException("Expected three coordinates for particle." + key);
        }
        JsonArray array = value.getAsJsonArray();
        return new Vec3(options.number(key, array.get(0)), options.number(key, array.get(1)), options.number(key, array.get(2)));
    }

    void send(ServerLevel level, Vec3 pos, @Nullable ServerPlayer recipient) {
        Vec3 center = pos.add(offset);
        if (recipient == null) {
            level.sendParticles(particle, center.x, center.y, center.z, count, spread.x, spread.y, spread.z, speed);
        } else {
            level.sendParticles(recipient, particle, false, false, center.x, center.y, center.z, count, spread.x, spread.y, spread.z, speed);
        }
    }
}
