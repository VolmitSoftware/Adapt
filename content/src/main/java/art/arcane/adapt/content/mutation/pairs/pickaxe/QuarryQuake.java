package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;

/** Pickaxes leading Kinetics, second ability: each Stone Skin stack adds armor toughness to Quake Guard's brace. */
public final class QuarryQuake extends PairAbility<QuarryQuake.Config> {
  private static final Id QUAKE_GUARD = Id.adapt("kinetics/quake_guard");
  private static final String SLOT = "quarry-quake";

  public QuarryQuake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("piston"));
    requires(PickaxeSignals.STONE_SKIN, QUAKE_GUARD);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().toughnessPerStackByLevel, level), 2), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !e.smashes() || getActiveLevel(player) <= 0
        || PickaxeSignals.stoneSkinStacks(player) <= 0 || PickaxeSignals.active(QUAKE_GUARD, player) == null
        || !player.hasAttribute(Attributes.ARMOR_TOUGHNESS)) {
      return;
    }
    fire(player, e.target(), player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int stacks = PickaxeSignals.stoneSkinStacks(player);
    if (stacks <= 0) {
      return Outcome.MISSED;
    }
    double toughness = stacks * byLevel(getConfig().toughnessPerStackByLevel, use.level());
    int ticks = Math.max(1, getConfig().braceTicks);
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.ARMOR_TOUGHNESS, toughness,
        AttributeOperation.ADD_VALUE, ticks);
    AxeFidelity.cue(this, player, PickaxesDeclarations.CUE_QUAKE_BRACE, FxArgs.EMPTY, FxPriority.TRANSITION,
        FxKind.FUNCTIONAL, player, () -> fx(player.location(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player)
        .particle(Particles.CLOUD, 8, 0, 0.1D, 0, 0.6D, 0.02D));
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Stone Skin stacks add armor toughness to Quake Guard's brace after a smash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor toughness per Stone Skin stack at levels 1, 2 and 3.", impact = "Higher values brace harder.")
    double[] toughnessPerStackByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Ticks the extra toughness lasts after the smash.", impact = "Higher values keep the brace longer.")
    int braceTicks = 60;
  }
}
