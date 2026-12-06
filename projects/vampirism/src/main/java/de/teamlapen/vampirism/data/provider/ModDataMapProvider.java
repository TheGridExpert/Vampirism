package de.teamlapen.vampirism.data.provider;

import de.teamlapen.vampirism.api.datamaps.*;
import de.teamlapen.vampirism.common.core.ModBlocks;
import de.teamlapen.vampirism.common.core.ModDataMaps;
import de.teamlapen.vampirism.common.core.ModEntities;
import de.teamlapen.vampirism.common.core.ModItems;
import de.teamlapen.vampirism.common.datamaps.*;
import de.teamlapen.vampirism.common.tags.ModItemTags;
import de.teamlapen.vampirism.common.world.entity.hunter.hearing.SoundKind;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.common.data.DataMapProvider;
import net.neoforged.neoforge.registries.datamaps.builtin.Compostable;
import net.neoforged.neoforge.registries.datamaps.builtin.NeoForgeDataMaps;
import net.neoforged.neoforge.registries.datamaps.builtin.Strippable;
import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

public class ModDataMapProvider extends DataMapProvider {

    public ModDataMapProvider(PackOutput packOutput, CompletableFuture<HolderLookup.Provider> lookupProvider) {
        super(packOutput, lookupProvider);
    }

    @Override
    protected void gather(HolderLookup.@NotNull Provider provider) {
        gatherCompostables(builder(NeoForgeDataMaps.COMPOSTABLES));
        gatherItemBlood(builder(ModDataMaps.ITEM_BLOOD_MAP));
        gatherFluidBloodConversion(builder(ModDataMaps.FLUID_BLOOD_CONVERSION_MAP));
        gatherEntityBlood(builder(ModDataMaps.ENTITY_BLOOD_MAP));
        gatherLiquidColors(builder(ModDataMaps.LIQUID_COLOR_MAP));
        gatherGarlicDiffuserFuel(builder(ModDataMaps.GARLIC_DIFFUSER_FUEL_MAP));
        gatherFogDiffuserFuel(builder(ModDataMaps.FOG_DIFFUSER_FUEL_MAP));
        gatherStrippables(builder(NeoForgeDataMaps.STRIPPABLES));
        gatherHunterLanding(builder(ModDataMaps.HUNTER_LANDING_MAP));
        gatherHunterHearing(builder(ModDataMaps.HUNTER_HEARING_MAP));
        gatherHunterVoices(builder(ModDataMaps.HUNTER_VOICE_MAP));
        gatherHunterThreats(builder(ModDataMaps.HUNTER_THREAT_MAP));
    }

    @SuppressWarnings("deprecation")
    private void gatherHunterThreats(Builder<HunterThreat, EntityType<?>> builder) {
        builder.add(EntityType.WARDEN.builtInRegistryHolder(), HunterThreat.of(15.0F, 20.0F, 36.0F, true), false);
    }

    public static Map<Holder<GameEvent>, Audibility> hunterHearingDefaults() {
        Map<Holder<GameEvent>, Audibility> defaults = new LinkedHashMap<>();
        Audibility steps = new Audibility(SoundKind.STEPS, 8.0F);
        Audibility water = new Audibility(SoundKind.WATER, 10.0F);
        Audibility build = new Audibility(SoundKind.BUILD, 10.0F);
        Audibility door = new Audibility(SoundKind.DOOR, 10.0F);
        defaults.put(GameEvent.STEP, steps);
        defaults.put(GameEvent.HIT_GROUND, steps);
        defaults.put(GameEvent.SWIM, water);
        defaults.put(GameEvent.SPLASH, water);
        defaults.put(GameEvent.ENTITY_DAMAGE, new Audibility(SoundKind.FIGHT, 12.0F));
        defaults.put(GameEvent.ENTITY_DIE, new Audibility(SoundKind.DEATH, 12.0F));
        defaults.put(GameEvent.PROJECTILE_SHOOT, new Audibility(SoundKind.SHOT, 16.0F));
        defaults.put(GameEvent.PROJECTILE_LAND, new Audibility(SoundKind.PROJECTILE_HIT, 8.0F));
        defaults.put(GameEvent.EXPLODE, new Audibility(SoundKind.EXPLOSION, 48.0F));
        defaults.put(GameEvent.PRIME_FUSE, new Audibility(SoundKind.HISS, 10.0F));
        defaults.put(GameEvent.BLOCK_DESTROY, build);
        defaults.put(GameEvent.BLOCK_PLACE, build);
        defaults.put(GameEvent.BLOCK_OPEN, door);
        defaults.put(GameEvent.BLOCK_CLOSE, door);
        defaults.put(GameEvent.CONTAINER_OPEN, door);
        defaults.put(GameEvent.CONTAINER_CLOSE, door);
        defaults.put(GameEvent.SHRIEK, new Audibility(SoundKind.ROAR, 32.0F));
        return defaults;
    }

    private void gatherHunterHearing(Builder<Audibility, GameEvent> builder) {
        hunterHearingDefaults().forEach((event, audibility) -> builder.add(event, audibility, false));
    }

    private void gatherHunterVoices(Builder<Audibility, SoundEvent> builder) {
        Audibility roar = new Audibility(SoundKind.ROAR, 32.0F);
        builder.add(SoundEvents.WARDEN_ROAR.location(), roar, false);
        builder.add(SoundEvents.WARDEN_EMERGE.location(), roar, false);
        builder.add(SoundEvents.RAVAGER_ROAR.location(), roar, false);
    }

    @SuppressWarnings("deprecation")
    private void gatherHunterLanding(Builder<HunterLanding, Block> builder) {
        builder.add(BlockTags.FALL_DAMAGE_RESETTING, new HunterLanding(1.0F, 0.0F), false);
        builder.add(BlockTags.BEDS, new HunterLanding(0.5F, 1.0F), false);
        builder.add(Blocks.HAY_BLOCK.builtInRegistryHolder(), new HunterLanding(1.0F, 0.2F), false);
        builder.add(Blocks.HONEY_BLOCK.builtInRegistryHolder(), new HunterLanding(1.0F, 0.2F), false);
        builder.add(Blocks.SLIME_BLOCK.builtInRegistryHolder(), new HunterLanding(1.0F, 0.0F), false);
        builder.add(Blocks.POWDER_SNOW.builtInRegistryHolder(), new HunterLanding(1.0F, 0.0F), false);
    }

    private void gatherLiquidColors(Builder<Integer, Item> builder) {
        builder.add(ModItemTags.HOLY_WATER, 0x6666FF, false);
        builder.add(ModItemTags.HOLY_WATER_SPLASH, 0x6666FF, false);
        builder.add(ModItems.PURE_BLOOD_0, 0x7c0805, false);
        builder.add(ModItems.PURE_BLOOD_1, 0x7d0503, false);
        builder.add(ModItems.PURE_BLOOD_2, 0x830000, false);
        builder.add(ModItems.PURE_BLOOD_3, 0x7e0e0e, false);
        builder.add(ModItems.PURE_BLOOD_4, 0x8e0000, false);
        builder.add(ModItemTags.GARLIC, 0xBBBBBB, false);
        builder.add(ModItemTags.PURIFIED_GARLIC, 0xBBBBBB, false);
    }

    private void gatherFogDiffuserFuel(Builder<IFogDiffuserFuel, Item> builder) {
        builder.add(ModItems.PURE_BLOOD_0, new FogDiffuserFuel(288000), false);
        builder.add(ModItems.PURE_BLOOD_1, new FogDiffuserFuel(432000), false);
        builder.add(ModItems.PURE_BLOOD_2, new FogDiffuserFuel(864000), false);
        builder.add(ModItems.PURE_BLOOD_3, new FogDiffuserFuel(1296000), false);
        builder.add(ModItems.PURE_BLOOD_4, new FogDiffuserFuel(1728000), false);
    }

    private void gatherGarlicDiffuserFuel(Builder<IGarlicDiffuserFuel, Item> builder) {
        builder.add(ModItems.PURIFIED_GARLIC, new GarlicDiffuserFuel(108000), false);
    }

    protected void gatherCompostables(Builder<Compostable, Item> compostables) {
        compostables.add(BuiltInRegistries.ITEM.wrapAsHolder(ModBlocks.VAMPIRE_ORCHID.get().asItem()), new Compostable(0.65F), false);
        compostables.add(BuiltInRegistries.ITEM.wrapAsHolder(ModBlocks.GARLIC.asItem()), new Compostable(0.65f), false);
    }

    @SuppressWarnings("deprecation")
    protected void gatherItemBlood(Builder<IItemBlood, Item> itemBlood) {
        itemBlood.add(Items.BEEF.builtInRegistryHolder(), new ItemBlood(200), false);
        itemBlood.add(Items.MUTTON.builtInRegistryHolder(), new ItemBlood(100), false);
        itemBlood.add(Items.PORKCHOP.builtInRegistryHolder(), new ItemBlood(100), false);
        itemBlood.add(Items.RABBIT.builtInRegistryHolder(), new ItemBlood(100), false);
        itemBlood.add(Items.CHICKEN.builtInRegistryHolder(), new ItemBlood(), false);
        itemBlood.add(Items.COOKED_CHICKEN.builtInRegistryHolder(), new ItemBlood(), false);
        itemBlood.add(Items.ROTTEN_FLESH.builtInRegistryHolder(), new ItemBlood(), false);
        itemBlood.add(Items.COOKED_MUTTON.builtInRegistryHolder(), new ItemBlood(), false);
        itemBlood.add(Items.COOKED_PORKCHOP.builtInRegistryHolder(), new ItemBlood(), false);
        itemBlood.add(Items.COOKED_RABBIT.builtInRegistryHolder(), new ItemBlood(), false);
        itemBlood.add(ModItems.HUMAN_HEART, new ItemBlood(200), false);
        itemBlood.add(ModItems.WEAK_HUMAN_HEART, new ItemBlood(100), false);
    }

    protected void gatherFluidBloodConversion(Builder<IFluidBloodConversion, Fluid> fluidConversions) {
        //fluidConversions.add(ModFluids.IMPURE_BLOOD, new FluidBloodConversion(0.75f), false);
    }

    protected void gatherEntityBlood(Builder<IEntityBlood, EntityType<?>> entityValues) {
        Function<EntityType<?>, Holder<EntityType<?>>> holder = BuiltInRegistries.ENTITY_TYPE::wrapAsHolder;

        entityValues.add(holder.apply(EntityType.COW), new EntityBloodEntry(10), false);
        entityValues.add(holder.apply(EntityType.PIG), new EntityBloodEntry(5), false);
        entityValues.add(holder.apply(EntityType.SHEEP), new EntityBloodEntry(5), false);
        entityValues.add(holder.apply(EntityType.CHICKEN), EntityBloodEntry.EMPTY, false);
        entityValues.add(holder.apply(EntityType.RABBIT), new EntityBloodEntry(2), false);
        entityValues.add(holder.apply(EntityType.WOLF), new EntityBloodEntry(5), false);
        entityValues.add(holder.apply(EntityType.MOOSHROOM), new EntityBloodEntry(10), false);
        entityValues.add(holder.apply(EntityType.OCELOT), new EntityBloodEntry(4), false);
        entityValues.add(holder.apply(EntityType.HORSE), new EntityBloodEntry(13), false);
        entityValues.add(holder.apply(EntityType.DONKEY), new EntityBloodEntry(13), false);
        entityValues.add(holder.apply(EntityType.MULE), new EntityBloodEntry(13), false);
        entityValues.add(holder.apply(EntityType.PARROT), EntityBloodEntry.EMPTY, false);
        entityValues.add(holder.apply(EntityType.LLAMA), new EntityBloodEntry(10), false);
        entityValues.add(holder.apply(EntityType.BEE), EntityBloodEntry.EMPTY, false);
        entityValues.add(holder.apply(EntityType.VILLAGER), new EntityBloodEntry(15), false);
        entityValues.add(ModEntities.VILLAGER_ANGRY, new EntityBloodEntry(15), false);
        entityValues.add(holder.apply(EntityType.POLAR_BEAR), new EntityBloodEntry(10), false);
        entityValues.add(holder.apply(EntityType.TRADER_LLAMA), new EntityBloodEntry(10), false);
        entityValues.add(holder.apply(EntityType.PANDA), new EntityBloodEntry(13), false);
        entityValues.add(holder.apply(EntityType.CAT), new EntityBloodEntry(3), false);
        entityValues.add(holder.apply(EntityType.TURTLE), new EntityBloodEntry(5), false);
        entityValues.add(holder.apply(EntityType.FOX), new EntityBloodEntry(4), false);
        entityValues.add(holder.apply(EntityType.SKELETON_HORSE), EntityBloodEntry.EMPTY, false);
        entityValues.add(holder.apply(EntityType.ALLAY), EntityBloodEntry.EMPTY, false);
        entityValues.add(holder.apply(EntityType.AXOLOTL), EntityBloodEntry.EMPTY, false);
        entityValues.add(holder.apply(EntityType.FROG), EntityBloodEntry.EMPTY, false);
        entityValues.add(holder.apply(EntityType.GOAT), new EntityBloodEntry(7), false);
        entityValues.add(holder.apply(EntityType.CAMEL), new EntityBloodEntry(15), false);
        entityValues.add(holder.apply(EntityType.SNIFFER), new EntityBloodEntry(20), false);
    }

    protected void gatherStrippables(Builder<Strippable, Block> strippables) {
        strippables.add(ModBlocks.DARK_SPRUCE_LOG, new Strippable(ModBlocks.STRIPPED_DARK_SPRUCE_LOG.get()), false);
        strippables.add(ModBlocks.DARK_SPRUCE_WOOD, new Strippable(ModBlocks.STRIPPED_DARK_SPRUCE_WOOD.get()), false);
        strippables.add(ModBlocks.CURSED_SPRUCE_LOG, new Strippable(ModBlocks.STRIPPED_CURSED_SPRUCE_LOG.get()), false);
        strippables.add(ModBlocks.CURSED_SPRUCE_WOOD, new Strippable(ModBlocks.STRIPPED_CURSED_SPRUCE_WOOD.get()), false);
    }
}
