package art.arcane.adapt.mod.fidelity.world;

import art.arcane.adapt.api.world.LootPort;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.mod.platform.ModConversions;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Loot tables from the server's reloadable registries: a container's table from {@link RandomizableContainer}, a
 * suspicious block's from its saved data, and single rolls that touch no container.
 */
public final class ModLootPort implements LootPort {
    private static final Id LOOTING = Id.minecraft("looting");
    private static final String LOOT_TABLE_TAG = "LootTable";
    private static final String LOOT_TABLE_SEED_TAG = "LootTableSeed";

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public Id lootTable(BlockRef container) {
        if (container == null || XpProvenance.wasPlaced(container)) {
            return null;
        }
        BlockEntity entity = blockEntity(container);
        if (!(entity instanceof RandomizableContainer randomizable)) {
            return null;
        }
        ResourceKey<LootTable> key = randomizable.getLootTable();
        return key == null ? null : ModConversions.id(key.location());
    }

    @Override
    public List<ItemRef> roll(Id lootTable, Loc at, PlayerRef looter, int luck) {
        ServerLevel level = at == null ? null : ModRefs.world(at.world());
        if (lootTable == null || level == null) {
            return List.of();
        }
        ServerPlayer player = looter == null ? null : ModRefs.player(looter);
        LootParams.Builder params = new LootParams.Builder(level)
            .withParameter(LootContextParams.ORIGIN, new Vec3(at.x(), at.y(), at.z()))
            .withLuck(luck + (player == null ? 0.0F : player.getLuck()));
        if (player != null) {
            params.withParameter(LootContextParams.THIS_ENTITY, player);
        }
        return rolled(table(level, ModConversions.identifier(lootTable)), params.create(LootContextParamSets.CHEST));
    }

    @Override
    public List<ItemRef> rollBrush(BlockRef suspicious, PlayerRef player) {
        BlockEntity entity = suspicious == null ? null : blockEntity(suspicious);
        if (!(entity instanceof BrushableBlockEntity brushable) || !(entity.getLevel() instanceof ServerLevel level)) {
            return List.of();
        }
        CompoundTag saved = brushable.saveWithoutMetadata(level.registryAccess());
        String table = saved.getString(LOOT_TABLE_TAG);
        ResourceLocation identifier = table.isEmpty() ? null : ResourceLocation.tryParse(table);
        if (identifier == null) {
            return List.of();
        }
        ServerPlayer looter = player == null ? null : ModRefs.player(player);
        BlockPos pos = brushable.getBlockPos();
        LootParams.Builder params = new LootParams.Builder(level)
            .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
            .withLuck(looter == null ? 0.0F : looter.getLuck());
        if (looter != null) {
            params.withParameter(LootContextParams.THIS_ENTITY, looter);
        }
        long seed = saved.getLong(LOOT_TABLE_SEED_TAG);
        List<ItemRef> items = rolled(table(level, identifier), params.create(LootContextParamSets.ARCHAEOLOGY), seed);
        brushable.setLootTable(null, 0L);
        brushable.setChanged();
        return items;
    }

    @Override
    public List<ItemRef> rollMob(LivingRef victim, PlayerRef killer, int looting) {
        LivingEntity entity = victim == null ? null : ModRefs.living(victim);
        if (entity == null || !(entity.level() instanceof ServerLevel level)) {
            return List.of();
        }
        ResourceKey<LootTable> key = entity.getLootTable();
        if (key == null) {
            return List.of();
        }
        ServerPlayer player = killer == null ? null : ModRefs.player(killer);
        LootParams.Builder params = new LootParams.Builder(level)
            .withParameter(LootContextParams.THIS_ENTITY, entity)
            .withParameter(LootContextParams.ORIGIN, entity.position());
        if (player == null) {
            params.withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic());
            return rolled(level.getServer().reloadableRegistries().getLootTable(key),
                params.create(LootContextParamSets.ENTITY));
        }
        params.withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(player))
            .withParameter(LootContextParams.ATTACKING_ENTITY, player)
            .withParameter(LootContextParams.LAST_DAMAGE_PLAYER, player)
            .withLuck(player.getLuck());
        // Looting reads the attacker's main hand, so the roll holds a copy enchanted to the asked level for its length.
        ItemStack hand = player.getItemBySlot(EquipmentSlot.MAINHAND);
        player.setItemSlot(EquipmentSlot.MAINHAND, withLooting(hand, looting));
        try {
            return rolled(level.getServer().reloadableRegistries().getLootTable(key),
                params.create(LootContextParamSets.ENTITY));
        } finally {
            player.setItemSlot(EquipmentSlot.MAINHAND, hand);
        }
    }

    private static ItemStack withLooting(ItemStack hand, int looting) {
        ItemRef copy = ModRefs.item(hand.isEmpty() ? new ItemStack(Items.STICK) : hand.copy());
        if (looting > 0) {
            copy.setEnchantment(LOOTING, looting);
        } else {
            copy.removeEnchantment(LOOTING);
        }
        return ModRefs.item(copy);
    }

    private static BlockEntity blockEntity(BlockRef block) {
        ServerLevel level = ModRefs.world(block.world());
        return level == null ? null : level.getBlockEntity(ModRefs.pos(block.pos()));
    }

    private static LootTable table(ServerLevel level, ResourceLocation identifier) {
        return identifier == null ? null
            : level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, identifier));
    }

    private static List<ItemRef> rolled(LootTable table, LootParams params) {
        return rolled(table, params, params.getLevel().getRandom().nextLong());
    }

    private static List<ItemRef> rolled(LootTable table, LootParams params, long seed) {
        if (table == null) {
            return List.of();
        }
        List<ItemRef> items = new ArrayList<>();
        for (ItemStack stack : table.getRandomItems(params, RandomSource.create(seed))) {
            if (!stack.isEmpty()) {
                items.add(ModRefs.item(stack));
            }
        }
        return items;
    }
}
