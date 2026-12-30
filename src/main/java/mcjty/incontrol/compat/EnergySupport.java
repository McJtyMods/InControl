package mcjty.incontrol.compat;

import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import team.reborn.energy.api.EnergyStorage;

import javax.annotation.Nullable;

public final class EnergySupport {

    private EnergySupport() {
    }

    public static int getEnergy(ItemStack stack) {
        return amount(EnergyStorage.ITEM.find(stack, ContainerItemContext.withConstant(stack)));
    }

    public static int getEnergy(ServerLevel level, BlockPos pos, @Nullable Direction side) {
        return amount(EnergyStorage.SIDED.find(level, pos, side));
    }

    private static int amount(@Nullable EnergyStorage storage) {
        return storage == null ? 0 : (int) Math.min(Integer.MAX_VALUE, storage.getAmount());
    }
}
