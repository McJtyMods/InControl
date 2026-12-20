package mcjty.incontrol.data;

import net.minecraft.nbt.NbtOps;

public final class DataStorageTestHelper {

    private DataStorageTestHelper() {
    }

    public static DataStorage reload(DataStorage data) {
        var tag = DataStorage.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow();
        return DataStorage.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
    }
}
