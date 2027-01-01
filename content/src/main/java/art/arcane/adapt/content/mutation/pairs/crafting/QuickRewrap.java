package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedIronFists;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Crafting leading Unarmed, third ability: worn out hand wraps rewrap themselves from carried string before the next punch. */
public final class QuickRewrap extends PairAbility<QuickRewrap.Config> {
  private static final Id STRING = Id.minecraft("string");

  public QuickRewrap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("white_wool"));
    requires(UnarmedIronFists.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stringByLevel, level)), 1);
    statLore(v, Format.pc(byLevel(getConfig().restoredByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.LOW)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !player.inventory().mainHand().isEmpty()) {
      return;
    }
    ItemRef wraps = player.inventory().offHand();
    if (Wraps.is(wraps) && Wraps.left(wraps) <= 0 && getActiveLevel(player) > 0
        && Parents.learned(player, UnarmedIronFists.ID)) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int string = byLevel(getConfig().stringByLevel, use.level());
    ItemRef wraps = player.inventory().offHand();
    if (!Wraps.is(wraps) || !player.inventory().contains(STRING, string)) {
      return Outcome.MISSED;
    }
    player.inventory().removeItem(STRING, string);
    int punches = (int) Math.round(Wraps.max(wraps) * byLevel(getConfig().restoredByLevel, use.level()));
    player.inventory().setOffHand(Wraps.withLeft(wraps, Math.max(1, punches)));
    Wraps.show(player, player.inventory().offHand());
    cue(player.location().add(0, 1, 0), new FxCue(CraftingPairCues.REWRAP, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter unused) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Hand wraps that wear out rewrap from string in your inventory before the next punch lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "String one rewrap uses at levels 1, 2 and 3.", impact = "Lower values rewrap cheaper.")
    int[] stringByLevel = {3, 2, 1};
    @ConfigDoc(value = "Share of the wraps' durability restored at levels 1, 2 and 3.", impact = "Higher values rewrap fuller.")
    double[] restoredByLevel = {0.5D, 0.75D, 1D};
  }
}
