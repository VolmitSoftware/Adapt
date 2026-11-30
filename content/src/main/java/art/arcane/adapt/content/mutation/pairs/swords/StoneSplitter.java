package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Swords leading Pickaxe, first ability: a sprinting sword swing into natural stone breaks a 1 by 2 hole with the
 * pickaxe on your hotbar, which pays the durability, and you lunge through it.
 */
public final class StoneSplitter extends PairAbility<StoneSplitter.Config> {
  private static final int HOTBAR = 9;

  public StoneSplitter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_pickaxe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().depthByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.LEFT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || e.clickedBlock() == null) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !SwordsKit.isSword(e.item()) || !SwordsKit.lunging(player)
        || !natural(e.clickedBlock()) || pickaxeSlot(player.inventory()) < 0) {
      return;
    }
    fire(player, null, e.clickedBlock().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc struck = use.at();
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    int slot = pickaxeSlot(inventory);
    if (struck == null || slot < 0) {
      return Outcome.MISSED;
    }
    @Nullable ItemRef pickaxe = inventory.item(slot);
    int broken = 0;
    for (BlockRef block : hole(player, struck, byLevel(getConfig().depthByLevel, use.level()))) {
      if (pickaxe == null || !natural(block) || !canBlockBreak(player, block.location())
          || !ProtectionProbes.callBlockBreak(player, block)) {
        continue;
      }
      if (block.breakNaturally(pickaxe)) {
        broken++;
        pickaxe = wear(pickaxe, getConfig().durabilityPerBlock);
      }
    }
    if (broken == 0) {
      return Outcome.MISSED;
    }
    inventory.setItem(slot, pickaxe);
    SwordsLungeStrike.surge(player, getConfig().throughSurge, 0.1D);
    fx(struck.add(0.5D, 0.5D, 0.5D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.CRIT, 10, 0.4D)
        .chord(Sounds.BLOCK_STONE_BREAK, 0.9F, 0.8F, Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 1.2F);
    return Outcome.INSTANT;
  }

  /** The blocks of a hole two high at your feet, {@code depth} deep from the struck column along your facing. */
  static List<BlockRef> hole(PlayerRef player, Loc struck, int depth) {
    Vec3 facing = LungeHelpers.facing(player);
    int dx = Math.abs(facing.x()) >= Math.abs(facing.z()) ? (int) Math.signum(facing.x()) : 0;
    int dz = dx == 0 ? (int) Math.signum(facing.z()) : 0;
    WorldRef world = struck.world();
    int feet = player.location().blockY();
    List<BlockRef> blocks = new ArrayList<>();
    for (int step = 0; step < depth; step++) {
      int x = struck.blockX() + (dx * step);
      int z = struck.blockZ() + (dz * step);
      blocks.add(world.blockAt(x, feet, z));
      blocks.add(world.blockAt(x, feet + 1, z));
    }
    return blocks;
  }

  private static boolean natural(BlockRef block) {
    return PickaxeBore.STONE.contains(block.type()) && !Mutations.farmed(block);
  }

  private static int pickaxeSlot(PlayerInventoryRef inventory) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      if (ItemKinds.isPickaxe(inventory.item(slot))) {
        return slot;
      }
    }
    return -1;
  }

  private static @Nullable ItemRef wear(ItemRef pickaxe, int amount) {
    if (pickaxe.isUnbreakable() || pickaxe.maxDamage() <= 0) {
      return pickaxe;
    }
    int damage = pickaxe.damage() + amount;
    if (damage >= pickaxe.maxDamage()) {
      return null;
    }
    pickaxe.setDamage(damage);
    return pickaxe;
  }

  @ConfigDescription("A sprinting sword swing into natural stone breaks a hole with your hotbar pickaxe.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks deep the hole goes at levels 1, 2 and 3.", impact = "Higher values cut deeper tunnels.")
    int[] depthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Pickaxe durability spent per block broken.", impact = "Higher values wear the pickaxe faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Forward push through the hole.", impact = "Higher values carry you farther through.")
    double throughSurge = 0.8D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
