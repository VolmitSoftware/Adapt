package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/** Crafting leading Ranged, second ability: one lingering potion tips more arrows, taking the rest from your pack. */
public final class TippingBatch extends PairAbility<TippingBatch.Config> {
  private static final Id TIPPED = Id.minecraft("tipped_arrow");
  private static final Id ARROW = Id.minecraft("arrow");

  public TippingBatch(MutationSlot slot) {
    super(slot, Config.class, TIPPED);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().arrowsByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (!TIPPED.equals(e.currentItem().type()) || !Refunds.takes(e) || Refunds.batch(e) || getActiveLevel(player) <= 0) {
      return;
    }
    // Leave the preview untouched so a refused click cannot leave an enlarged stack in the slot.
    ItemRef tipped = e.currentItem().copy();
    SkillCrafting.afterCraft(e, receipt -> fire(player, null, player.location(), false, tipped));
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemRef tipped = context(ItemRef.class);
    if (tipped == null) {
      return Outcome.MISSED;
    }
    int wanted = Math.min(tipped.maxStackSize(), byLevel(getConfig().arrowsByLevel, use.level())) - tipped.amount();
    if (wanted <= 0) {
      return Outcome.MISSED;
    }
    ItemRef plain = AdaptApi.platform().host().items().create(ARROW, 1);
    int taken = use.player().inventory().removeSimilar(plain, wanted);
    if (taken <= 0) {
      return Outcome.MISSED;
    }
    Refunds.give(use.player(), tipped.copyWithAmount(taken));
    FxArgs.Builder args = FxArgs.builder().vector("direction", use.player().location().direction());
    Rgb tint = tipped.potionContents().map(PotionContents::color).orElse(null);
    if (tint != null) {
      args.color("tint", tint);
    }
    cue(Refunds.bench(use.player()), new FxCue(CraftingPairCues.TIPPING_BATCH, args.build()), FxPriority.AMBIENT,
        FxKind.AESTHETIC, use.player(), (FxEmitter unused) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("One lingering potion tips more arrows than eight, taking the extra plain arrows from your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Arrows one potion tips at levels 1, 2 and 3.", impact = "Higher values tip more arrows per potion.")
    int[] arrowsByLevel = {24, 40, 64};
  }
}
