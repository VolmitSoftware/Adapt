package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Crafting leading Swords, third ability: a Masterwork sword regains durability on each kill. */
public final class MendedEdge extends PairAbility<MendedEdge.Config> {
  public MendedEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().repairByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || e.entity() instanceof PlayerRef || getActiveLevel(killer) <= 0) {
      return;
    }
    ItemRef sword = killer.inventory().mainHand();
    if (!sword.type().path().endsWith("_sword") || sword.damage() <= 0 || !Forging.isMasterwork(sword)) {
      return;
    }
    fire(killer, null, killer.location(), Mutations.farmed(killer, e.entity()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef sword = player.inventory().mainHand();
    if (sword.damage() <= 0 || !Forging.isMasterwork(sword)) {
      return Outcome.MISSED;
    }
    ItemRef mended = sword.copy();
    mended.setDamage(Math.max(0, sword.damage() - byLevel(getConfig().repairByLevel, use.level())));
    player.inventory().setMainHand(mended);
    cue(player, FxCue.of(CraftingPairCues.MENDED_EDGE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A sword with a Masterwork bonus regains durability on each kill.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability regained per kill at levels 1, 2 and 3.", impact = "Higher values keep Masterwork swords sharper.")
    int[] repairByLevel = {1, 2, 3};
  }
}
