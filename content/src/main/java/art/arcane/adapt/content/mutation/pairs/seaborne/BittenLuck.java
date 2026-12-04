package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Seaborne leading Hunter, third ability: for a while after you take a hit, your Luck doubles. */
public final class BittenLuck extends PairAbility<BittenLuck.Config> {
  private static final String SLOT = "bitten-luck";

  public BittenLuck(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && e.damage() > 0D && getActiveLevel(player) > 0
        && player.attributeValue(Attributes.LUCK) > 0D) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.LUCK, 1D,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, byLevel(getConfig().ticksByLevel, use.level()));
    AxeFidelity.cue(this, player, SeaborneDeclarations.Cues.LUCKY_BITE, FxArgs.EMPTY, FxPriority.AMBIENT,
        FxKind.AESTHETIC, player,
        () -> fx(player.location().add(0D, 1D, 0D), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
        .particle(Particles.HAPPY_VILLAGER, 4, 0D, 0.3D, 0D, 0.3D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("For a while after a creature hits you, your Luck doubles, Fish Whisperer's included.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the doubled Luck lasts after a hit at levels 1, 2 and 3.", impact = "Higher values keep the luck longer.")
    int[] ticksByLevel = {200, 300, 400};
  }
}
