package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.text.Format;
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

/** Pickaxes leading Excavation, third ability: when Repair Rhythm fixes your pickaxe, the hotbar shovel is fixed too. */
public final class SharedRhythm extends PairAbility<SharedRhythm.Config> {
  private static final int HOTBAR = 9;
  private final RhythmWatch watch = new RhythmWatch(
      (PlayerRef player, int restored) -> fire(player, null, player.location(), false, new Repair(restored)));

  public SharedRhythm(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
    requires(PickaxeSignals.REPAIR_RHYTHM);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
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
    if (getActiveLevel(player) > 0 && ItemKinds.isPickaxe(player.inventory().mainHand())
        && PickaxeSignals.anyActive(player, PickaxeSignals.REPAIR_RHYTHM, PickaxeSignals.ETERNAL_PICK)) {
      if (PickaxeSignals.dugOre(e)) {
        fire(player, null, player.location(), false, new Repair(byLevel(getConfig().oreRepairByLevel, getActiveLevel(player))));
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
    Repair repair = context(Repair.class);
    if (repair == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int amount = (int) Math.round(repair.restored() * byLevel(getConfig().shareByLevel, use.level()));
    for (int slot = 0; slot < HOTBAR && amount > 0; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && ItemKinds.isShovel(item) && item.damage() > 0) {
        item.setDamage(Math.max(0, item.damage() - amount));
        player.inventory().setItem(slot, item);
        AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_SLOT_HOP, FxArgs.EMPTY, FxPriority.AMBIENT,
            FxKind.AESTHETIC, player,
            () -> fx(player.location().add(0, 1, 0), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
            .particle(Particles.WAX_ON, 2, 0, 0.2D, 0, 0.2D, 0.02D));
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  record Repair(int restored) {
  }

  @ConfigDescription("Each natural ore strike sends a repair to a shovel on your hotbar. Repair Rhythm also shares the wear it fixes on your pickaxe.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Base durability shared with a shovel for mining natural ore.", impact = "The normal rank share applies to this base.")
    int[] oreRepairByLevel = {12, 20, 32};
    @ConfigDoc(value = "Share of each pickaxe repair given to the shovel at levels 1, 2 and 3.", impact = "Higher values mend the shovel faster.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
  }
}
