package com.azure.pathogenesis.block;

import com.azure.pathogenesis.Pathogenesis;
import com.azure.pathogenesis.contamination.ContaminationPalette;
import com.azure.pathogenesis.contamination.PathogenClimate;
import com.azure.pathogenesis.contamination.PathogenZone;
import com.azure.pathogenesis.contamination.PathogenZoneManager;
import com.azure.pathogenesis.exposure.ExposureType;
import com.azure.pathogenesis.exposure.PathogenExposureHelper;
import com.azure.pathogenesis.registry.PathogenDamageTypes;
import com.azure.pathogenesis.registry.PathogenTags;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;

@SuppressWarnings("unused")
public class InfectedFoliageBlock extends VineBlock {

    public static final MapCodec<InfectedFoliageBlock> CODEC = simpleCodec(InfectedFoliageBlock::new);

    public InfectedFoliageBlock(Properties properties) {
        super(properties);
    }

    @Override
    @SuppressWarnings("unchecked")
    public @NotNull MapCodec<VineBlock> codec() {
        return (MapCodec<VineBlock>) (MapCodec<? extends VineBlock>) CODEC;
    }

    @Override
    protected void randomTick(
        @NotNull BlockState state,
        @NotNull ServerLevel level,
        @NotNull BlockPos pos,
        @NotNull RandomSource random
    ) {
        var zone = PathogenZoneManager.findZone(level, pos);
        if (zone == null || !zone.stage().allowsFlora()) {
            return;
        }
        var config = Pathogenesis.getConfig().floraConfigs;
        var activity = config.pathogenPlantGrowthRate
            * PathogenClimate.floraGrowthMultiplier(level, pos)
            * zone.phase().activity();
        if (activity <= 0.0D) {
            return;
        }

        if (random.nextDouble() < Math.min(1.0D, config.infectedFoliageClimbChance * activity)) {
            super.randomTick(state, level, pos, random);
        }

        var current = level.getBlockState(pos);
        if (
            current.is(this)
                && random.nextDouble() < Math.min(1.0D, config.infectedFoliageInfectChance * activity)
        ) {
            infectTouching(level, zone, pos, current, random);
        }
    }

    private void infectTouching(
        ServerLevel level,
        PathogenZone zone,
        BlockPos pos,
        BlockState state,
        RandomSource random
    ) {
        var candidates = new ArrayList<BlockPos>(5);
        for (var direction : Direction.values()) {
            var target = pos.relative(direction);
            if (!level.isLoaded(target)) {
                continue;
            }
            var targetState = level.getBlockState(target);
            var touching = isAttached(state, direction) || targetState.is(Blocks.VINE);
            if (touching && ContaminationPalette.canContaminate(targetState)) {
                candidates.add(target);
            }
        }
        if (candidates.isEmpty()) {
            return;
        }
        var target = candidates.get(random.nextInt(candidates.size()));
        if (!zone.isChilled() && random.nextDouble() >= PathogenClimate.localSpreadMultiplier(level, target)) {
            return;
        }
        PathogenZoneManager.contaminate(
            level,
            zone,
            target,
            Pathogenesis.getConfig().contaminationConfigs.pathogenMaxRadius
        );
    }

    public static boolean isAttached(BlockState state, Direction direction) {
        var property = PROPERTY_BY_DIRECTION.get(direction);
        return property != null && state.hasProperty(property) && state.getValue(property);
    }

    public static BlockState copyFaces(BlockState from, BlockState to) {
        for (var property : PROPERTY_BY_DIRECTION.values()) {
            if (from.hasProperty(property) && to.hasProperty(property)) {
                to = to.setValue(property, from.getValue(property));
            }
        }
        return to;
    }

    @Override
    protected void entityInside(@NotNull BlockState state, Level level, @NotNull BlockPos pos, @NotNull Entity entity) {
        if (level.isClientSide() || !(entity instanceof LivingEntity living)) {
            return;
        }
        PathogenExposureHelper.contact(living, ExposureType.CONTACT);

        var config = Pathogenesis.getConfig().floraConfigs;
        if (shouldPrick(living, config.infectedFoliageDamage, config.infectedFoliageDamageInterval)) {
            living.hurt(
                PathogenDamageTypes.source(level, PathogenDamageTypes.INFECTED_FOLIAGE),
                config.infectedFoliageDamage
            );
        }
    }

    private static boolean shouldPrick(LivingEntity living, float damage, int interval) {
        if (damage <= 0.0F) {
            return false;
        }
        if (Math.floorMod(living.tickCount + living.getId(), Math.max(1, interval)) != 0) {
            return false;
        }
        if (living.getType().is(PathogenTags.Entities.FOLIAGE_DAMAGE_IMMUNE)) {
            return false;
        }
        return !hasProtectiveArmor(living);
    }

    public static boolean hasProtectiveArmor(LivingEntity living) {
        if (isProtectiveArmor(living.getItemBySlot(EquipmentSlot.BODY))) {
            return true;
        }
        for (var slot : EquipmentSlot.values()) {
            if (
                slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR
                    && !isProtectiveArmor(living.getItemBySlot(slot))
            ) {
                return false;
            }
        }
        return true;
    }

    private static boolean isProtectiveArmor(ItemStack stack) {
        return !stack.isEmpty()
            && !stack.is(PathogenTags.Items.FOLIAGE_PERMEABLE_ARMOR)
            && stack.getItem() instanceof ArmorItem;
    }

    public int getFlammability(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return 60;
    }

    public int getFireSpreadSpeed(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return 100;
    }
}
