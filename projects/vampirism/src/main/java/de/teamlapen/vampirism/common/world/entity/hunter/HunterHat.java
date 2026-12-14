package de.teamlapen.vampirism.common.world.entity.hunter;

import de.teamlapen.vampirism.common.core.ModItems;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.ByIdMap;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import org.jspecify.annotations.Nullable;

import java.util.function.IntFunction;
import java.util.function.Supplier;

public enum HunterHat implements StringRepresentable {
    NONE("none", null),
    BROAD("broad", ModItems.HUNTER_HAT_BROAD),
    TALL("tall", ModItems.HUNTER_HAT_TALL);

    public static final StringRepresentable.EnumCodec<HunterHat> CODEC = StringRepresentable.fromEnum(HunterHat::values);
    private static final IntFunction<HunterHat> BY_ID = ByIdMap.continuous(Enum::ordinal, values(), ByIdMap.OutOfBoundsStrategy.ZERO);
    public static final StreamCodec<ByteBuf, HunterHat> STREAM_CODEC = ByteBufCodecs.idMapper(BY_ID, Enum::ordinal);

    private final String name;
    private final @Nullable Supplier<? extends ItemLike> item;

    HunterHat(String name, @Nullable Supplier<? extends ItemLike> item) {
        this.name = name;
        this.item = item;
    }

    public ItemStack createStack() {
        return this.item == null ? ItemStack.EMPTY : new ItemStack(this.item.get());
    }

    @Override
    public String getSerializedName() {
        return this.name;
    }
}
