package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Herbalism leading Crafting, second ability: food you crafted yourself feeds you more when you eat it. Each craft adds
 * to a per-player tally that eating spends.
 */
public final class HandBakedMeals extends PairAbility<HandBakedMeals.Config> {
  private final HerbalismG1Parts.Tally tally = new HerbalismG1Parts.Tally();

  public HandBakedMeals(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("pumpkin_pie"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + byLevel(getConfig().bonusByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ItemCraftedEvent e) {
    PlayerRef player = e.player();
    ItemRef crafted = e.crafted();
    if (crafted == null || crafted.isEmpty() || getActiveLevel(player) <= 0
        || !(HerbalismHungryHippo.isFood(crafted.type()) || AdaptApi.platform().host().items().isEdible(crafted.type()))) {
      return;
    }
    if (!HerbalismDeclarations.HANDMADE.write(crafted, player.uuid())) {
      tally.add(player, crafted.type(), crafted.amount());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    Id food = e.item().type();
    boolean made = Declarations.registered()
        ? HerbalismDeclarations.HANDMADE.read(e.item()).map(player.uuid()::equals).orElse(false)
        : tally.of(player, food) > 0;
    if (getActiveLevel(player) > 0 && made) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    if (!Declarations.registered()) {
      tally.add(player, e.item().type(), -1);
    }
    HerbalismHungryHippo.feed(player, byLevel(getConfig().bonusByLevel, use.level()));
    HerbalismFidelity.cue(this, player, "hand_baked", FxArgs.EMPTY, FxPriority.AMBIENT, FxKind.AESTHETIC,
        player, fx -> fx.particle(Particles.COMPOSTER, 1, 0.28D, 1.08D, 0.24D, 0D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Food you crafted yourself feeds you more.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra food and saturation each meal gives at levels 1, 2 and 3.", impact = "Higher values make your cooking more filling.")
    int[] bonusByLevel = {1, 2, 3};
  }
}
