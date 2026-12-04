package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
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
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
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
import java.util.Comparator;
import java.util.List;

/**
 * Swords leading Pickaxe, first ability: a sprinting sword swing into natural stone breaks a 1 by 2 hole with the
 * pickaxe on your hotbar, which pays the durability, and you lunge through it.
 */
public final class StoneSplitter extends PairAbility<StoneSplitter.Config> {
  private static final int HOTBAR = 9;

  public StoneSplitter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_pickaxe"));
    requires(SwordsLungeStrike.ID);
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
    List<BlockRef> hole = hole(player, struck, byLevel(getConfig().depthByLevel, use.level()));
    if (BreakWavePort.current().available()) {
      return staged(player, inventory, slot, pickaxe, hole, struck) ? Outcome.INSTANT : Outcome.MISSED;
    }
    int broken = 0;
    for (BlockRef block : hole) {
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
    through(player, struck);
    return Outcome.INSTANT;
  }

  /** Breaks the hole as a quick staged wave, nearest block first, and lunges through once it is open. */
  private boolean staged(PlayerRef player, PlayerInventoryRef inventory, int slot, @Nullable ItemRef pickaxe,
                         List<BlockRef> hole, Loc struck) {
    List<BlockRef> ordered = new ArrayList<>();
    for (BlockRef block : hole) {
      if (pickaxe != null && natural(block) && canBlockBreak(player, block.location())
          && ProtectionProbes.callBlockBreak(player, block)) {
        ordered.add(block);
      }
    }
    if (ordered.isEmpty()) {
      return false;
    }
    Vec3 eye = player.eyeLocation().position();
    ordered.sort(Comparator.comparingDouble((BlockRef block) -> block.location().position().distanceSquared(eye)));
    ItemRef[] held = {pickaxe};
    return BreakWavePort.current().start(player, ordered, new BreakWaveSpec(2, getConfig().stageTicks, (BlockRef block) -> {
      if (held[0] != null && natural(block) && block.breakNaturally(held[0])) {
        held[0] = wear(held[0], getConfig().durabilityPerBlock);
        inventory.setItem(slot, held[0]);
      }
    }, () -> {
      if (player.isOnline()) {
        through(player, struck);
      }
    }));
  }

  private void through(PlayerRef player, Loc struck) {
    SwordsLungeStrike.surge(player, getConfig().throughSurge, 0.1D, LungeHelpers.LUNGE_PUSH);
    cue(struck.add(0.5D, 0.5D, 0.5D), new FxCue(SwordsPairCues.STONE_SPLITTER, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .burst(Particles.CRIT, 10, 0.4D)
        .chord(Sounds.BLOCK_STONE_BREAK, 0.9F, 0.8F, Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 1.2F));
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
    @ConfigDoc(value = "Ticks each block shows its cracks before it breaks where staged breaking runs.", impact = "Higher values open the hole slower.")
    int stageTicks = 1;
    @ConfigDoc(value = "Forward push through the hole.", impact = "Higher values carry you farther through.")
    double throughSurge = 0.8D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
