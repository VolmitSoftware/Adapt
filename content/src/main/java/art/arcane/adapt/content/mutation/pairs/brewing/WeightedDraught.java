package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsHeavyFrame;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Brewing leading Kinetics, third ability: drinking your own brew with a mace or spear on the hotbar braces you with Heavy
 * Frame's knockback resistance for a while, without its slowdown.
 */
public final class WeightedDraught extends PairAbility<WeightedDraught.Config> {
  public WeightedDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    needs(PlatformNeed.partialAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, "no explosion knockback resistance"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().braceMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (!e.isCancelled() && getActiveLevel(player) > 0 && Brews.brewedBy(e.item(), player)
        && Brews.onHotbar(player, (ItemRef item) -> ItemKinds.isMace(item) || ItemKinds.isSpear(item))) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    KineticsHeavyFrame frame = PairAbility.owned(KineticsHeavyFrame.ID, KineticsHeavyFrame.class);
    int level = frame == null ? 1 : Math.max(1, Brews.parentLevel(frame, player));
    double knockback = frame == null || !frame.isEnabled() ? getConfig().fallbackResistance : frame.getKbResist(level);
    double blast = frame == null || !frame.isEnabled() ? getConfig().fallbackResistance : frame.getExplosionResist(level);
    long millis = byLevel(getConfig().braceMillisByLevel, use.level());
    AdaptAttributeService attributes = AdaptAttributeService.get();
    int weight = (int) Math.round(knockback / BrewingDeclarations.WEIGHT_STEP);
    if (!BrewingDeclarations.registered() || weight <= 0) {
      attributes.applyTimed(player, getId().toString(), "brace", Attributes.KNOCKBACK_RESISTANCE, knockback,
          AttributeOperation.ADD_VALUE, millis / 50L);
    }
    attributes.applyTimed(player, getId().toString(), "blast", Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, blast,
        AttributeOperation.ADD_VALUE, millis / 50L);
    HudStatus.duration(player.uuid(), this, System.currentTimeMillis(), millis);
    Brews.mark(player, AdaptIds.Effects.WEIGHTED, (int) (millis / 50L), Math.max(1, weight));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your brew drunk with a mace or spear on the hotbar braces you against knockback.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the brace lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you planted longer.")
    long[] braceMillisByLevel = {20_000L, 40_000L, 60_000L};
    @ConfigDoc(value = "Knockback resistance when Heavy Frame is disabled.", impact = "Higher values resist more knockback.")
    double fallbackResistance = 0.6D;
  }
}
