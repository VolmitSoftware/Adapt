package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/** Unarmed leading Kinetics, third ability: a hit taken mid combo braces you as Quake Guard does. */
public final class IronBrace extends PairAbility<IronBrace.Config> {
  private static final Id SHEEN = LayerLook.declare(Id.adapt("unarmed/iron_sheen"), LayerLook.tint(Id.minecraft("iron_block"), 0xCCE0E0E0));
  public IronBrace(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
    needs(PlatformNeed.attribute(Attributes.KNOCKBACK_RESISTANCE));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().braceTicksByLevel, level) * 50D, 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0
        && UnarmedKit.stacks(player) >= getConfig().minStacks) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = byLevel(getConfig().braceTicksByLevel, use.level());
    AdaptAttributeService.get().applyTimed(player, getId().toString(), "brace", Attributes.KNOCKBACK_RESISTANCE,
        getConfig().resistance, AttributeOperation.ADD_VALUE, ticks);
    UnarmedKit.holdCombo(player);
    UnarmedFx.layer(player, SHEEN, 1, null, ticks, null);
    cue(player.location(), FxCue.of(UnarmedDeclarations.cue("brace")), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> MotionRigs.gust(this, player.location(), 1.2D, 0.35D, 9, Rgb.of(0xDCE4EE), FxKind.AESTHETIC, player));
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Taking a hit with a Combo Chain of 3 or more braces you as Quake Guard does.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the brace lasts at levels 1, 2 and 3.", impact = "Higher values keep you planted longer.")
    int[] braceTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Combo stacks you need when the hit lands.", impact = "Lower values brace in shorter chains.")
    int minStacks = 3;
    @ConfigDoc(value = "Knockback resistance the brace adds.", impact = "Higher values push you back less; 1 stops it.")
    double resistance = 1D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
