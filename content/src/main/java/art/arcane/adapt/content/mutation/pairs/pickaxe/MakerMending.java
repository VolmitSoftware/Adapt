package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Pickaxes leading Crafting, second ability: each Repair Rhythm repair also mends the damaged tool or armor piece
 * in your off hand.
 */
public final class MakerMending extends PairAbility<MakerMending.Config> {
  private final RhythmWatch watch = new RhythmWatch(
      (PlayerRef player, int restored) -> fire(player, null, player.location(), false));

  public MakerMending(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chipped_anvil"));
    requires(PickaxeSignals.REPAIR_RHYTHM);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().repairByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOWEST)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    ItemRef off = player.inventory().offHand();
    if (getActiveLevel(player) > 0 && ItemKinds.isPickaxe(player.inventory().mainHand()) && mendable(off)
        && PickaxeSignals.anyActive(player, PickaxeSignals.REPAIR_RHYTHM, PickaxeSignals.ETERNAL_PICK)) {
      if (PickaxeSignals.dugOre(e)) {
        fire(player, null, player.location(), false, e);
      } else {
        watch.broke(player);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    watch.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef off = player.inventory().offHand();
    if (!mendable(off)) {
      return Outcome.MISSED;
    }
    int[] points = context(BlockBreakEvent.class) == null ? getConfig().repairByLevel : getConfig().oreRepairByLevel;
    off.setDamage(Math.max(0, off.damage() - Math.max(0, byLevel(points, use.level()))));
    player.inventory().setOffHand(off);
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_MEND_ARC, FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC,
        player, () -> fx(player.location().add(0, 1, 0), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
        .particle(Particles.WAX_ON, 2, 0, 0.2D, 0, 0.2D, 0.02D));
    return Outcome.INSTANT;
  }

  static boolean mendable(ItemRef item) {
    return item != null && !item.isEmpty() && item.maxDamage() > 0 && item.damage() > 0
        && (ItemKinds.isTool(item) || ItemKinds.isHelmet(item) || ItemKinds.isChestplate(item)
        || ItemKinds.isLeggings(item) || ItemKinds.isBoots(item) || BlockingShields.isShield(item));
  }

  @ConfigDescription("Carry damaged gear in your off hand. Each natural ore you strike repairs it in bulk. Repair Rhythm also mends it between veins.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability returned to offhand gear per hand-mined ore.", impact = "Higher values restore worn tools and armor sooner.")
    int[] oreRepairByLevel = {8, 16, 32};
    @ConfigDoc(value = "Durability restored to the off-hand item per repair at levels 1, 2 and 3.", impact = "Higher values mend it faster.")
    int[] repairByLevel = {2, 3, 4};
  }
}
