package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSecondWind;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/** Unarmed leading Herbalism, second ability: Second Wind eats a crop from your inventory for a bigger refill. */
public final class FieldSnack extends PairAbility<FieldSnack.Config> {
  private static final int FULL = 20;
  private static final int STORAGE_SLOTS = 36;

  public FieldSnack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("carrot"));
    requires(UnarmedSecondWind.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().foodByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef player = victim instanceof PlayerRef ? null : UnarmedSecondWind.directPlayerKiller(e);
    if (player == null || getActiveLevel(player) <= 0 || !UnarmedKit.bareHanded(player)
        || UnarmedKit.learned(UnarmedSecondWind.ID, player) <= 0 || player.foodLevel() >= FULL) {
      return;
    }
    fire(player, victim, victim.location(), Mutations.farmed(player, victim));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      ItemRef item = inventory.item(slot);
      if (item != null && !item.isEmpty() && HerbalismGrowables.isProduce(item.type())) {
        ItemRef bite = item.copyWithAmount(1);
        item.setAmount(item.amount() - 1);
        inventory.setItem(slot, item.amount() > 0 ? item : AdaptApi.platform().host().items().empty());
        player.setFoodLevel(Math.min(FULL, player.foodLevel() + byLevel(getConfig().foodByLevel, use.level())));
        UnarmedFx.flyIn(bite, player.location().add(player.location().direction().multiply(0.6D)).add(0D, 0.9D, 0D), player);
        cue(player.location(), FxCue.of(UnarmedDeclarations.cue("field_snack")), FxPriority.TRANSITION, FxKind.AESTHETIC,
            player, (FxEmitter fx) -> fx.sound(Sounds.ENTITY_GENERIC_EAT, 0.7F, 1.1F));
        return Outcome.INSTANT;
      }
    }
    return Outcome.MISSED;
  }

  @ConfigDescription("Second Wind eats a crop from your inventory for a bigger refill.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra food the eaten crop gives at levels 1, 2 and 3.", impact = "Higher values refill more per kill.")
    int[] foodByLevel = {2, 3, 4};
  }
}
