package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsPhalanxReach;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeChisel;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.concurrent.ThreadLocalRandom;

/** Kinetics leading Pickaxe, third ability: a spear strike on an ore in Phalanx Reach chisels it as Ore Chisel does. */
public final class SpearChisel extends PairAbility<SpearChisel.Config> {
  private static final Id CUE_CHIP = Id.adapt("kinetics/spear_chisel");
  private static final double HAND_REACH = 4.5D;

  public SpearChisel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate_iron_ore"));
    requires(KineticsPhalanxReach.ID, PickaxeChisel.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraReachByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().dropChance, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (e.action().isLeftClick()) {
      strike(e.player(), e.clickedBlock());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerAnimationEvent e) {
    if (!e.isCancelled() && e.animation() == PlayerAnimationEvent.Animation.ARM_SWING) {
      strike(e.player(), null);
    }
  }

  private void strike(PlayerRef p, BlockRef clicked) {
    if (!ItemKinds.isSpear(p.inventory().mainHand()) || getActiveLevel(p) <= 0
        || KineticsKit.learned(KineticsPhalanxReach.ID, p) <= 0 || KineticsKit.learned(PickaxeChisel.ID, p) <= 0
        || LungeBore.hotbarPickaxe(p) < 0) {
      return;
    }
    BlockRef target = clicked != null ? clicked
        : p.targetBlock(HAND_REACH + byLevel(getConfig().extraReachByLevel, getActiveLevel(p)));
    if (target == null || !ItemKinds.isOre(target.state()) || PickaxeChisel.getDropFor(target.type()) == null) {
      return;
    }
    fire(p, null, target.center(), Mutations.farmed(target), target);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef target = context(BlockRef.class);
    PlayerRef p = use.player();
    int slot = LungeBore.hotbarPickaxe(p);
    if (target == null || slot < 0 || !canBlockBreak(p, target.location())) {
      return Outcome.MISSED;
    }
    ItemRef drop = PickaxeChisel.getDropFor(target.type());
    ItemRef pickaxe = p.inventory().item(slot).copy();
    if (drop == null || !PickaxeChisel.admits(p, target, pickaxe)) {
      return Outcome.MISSED;
    }
    LungeBore.wear(p.inventory(), slot, getConfig().wearPerChisel);
    if (ThreadLocalRandom.current().nextDouble() < getConfig().dropChance) {
      if (FlyInPort.current().available() && FlyInPort.current().fly(drop, target.center(), p, FlyInSpec.SINGLE)) {
        AdaptApi.scheduler().runEntity(p, () -> {
          for (ItemRef left : p.inventory().addItem(drop.copy())) {
            p.world().dropItemNaturally(p.location().position(), left);
          }
        }, FlyInSpec.SINGLE.travelTicks());
      } else {
        target.world().dropItemNaturally(target.center().position(), drop);
      }
    }
    cue(target.center(), KineticsKit.cue(CUE_CHIP, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 6, 0, 0, 0, 0.08D, 0.1D)
        .sound(Sounds.BLOCK_STONE_HIT, 0.8F, 1.6F));
    PickaxeChisel.crack(p, target, pickaxe);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A spear strike on an ore within Phalanx Reach chisels it as Ore Chisel does, from farther away.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach past arm's length at levels 1, 2 and 3, in blocks.", impact = "Higher values chisel ores from farther away.")
    double[] extraReachByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Chance each chisel knocks loose an extra ore.", impact = "Higher values give more ore per strike.")
    double dropChance = 0.3D;
    @ConfigDoc(value = "Durability taken from the hotbar pickaxe per chisel.", impact = "Higher values wear the pickaxe faster.")
    int wearPerChisel = 3;

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
