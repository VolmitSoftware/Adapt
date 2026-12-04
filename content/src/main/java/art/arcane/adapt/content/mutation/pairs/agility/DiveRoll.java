package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Agility leading Kinetics, third ability: rolling out of a mace dive leaves you braced as if you had landed a smash,
 * with Resistance and knockback resistance for a few seconds.
 */
public final class DiveRoll extends PairAbility<DiveRoll.Config> {
  private static final Id CUE = Id.adapt("agility/dive_roll");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final String SLOT = "dive-roll";
  private final AgilityMoves.RollSpotter rolls = new AgilityMoves.RollSpotter();

  public DiveRoll(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hay_block"));
    requires(Untouchable.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().braceTicksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0
        && ItemKinds.isMace(player.inventory().mainHand()) && player.fallDistance() >= getConfig().diveBlocks) {
      rolls.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && rolls.rolled(e) >= 0D) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) byLevel(getConfig().braceTicksByLevel, use.level());
    player.addEffect(EffectInstance.of(RESISTANCE, ticks, 0));
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE,
        getConfig().knockbackResistance, AttributeOperation.ADD_VALUE, ticks);
    Vec3 side = player.location().direction().withY(0D);
    Loc impact = side.lengthSquared() <= 1.0E-4D ? player.location()
        : player.location().add(new Vec3(-side.z(), 0D, side.x()).normalize().multiply(0.6D));
    if (ShockPort.current().available()) {
      ShockPort.current().shock(impact, new ShockSpec(getConfig().shockRadius, 0D, 4, player));
    }
    cue(impact, new FxCue(CUE, FxArgs.builder().id("ability", getId()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      MotionRigs.gust(this, impact, 0.3D, 1.9D, 9, Rgb.of(0xE0D4BC), FxKind.AESTHETIC, player);
      MotionRigs.crack(this, impact, 0.9D, 12, FxKind.AESTHETIC, player);
      fx.sound(Sounds.BLOCK_ANVIL_LAND, 0.4F, 1.6F);
    });
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Rolling out of a mace dive braces you with Resistance and knockback resistance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the small shock ring the landing throws beside the mace, in blocks.", impact = "Higher values draw a wider ring.")
    double shockRadius = 1.5D;
    @ConfigDoc(value = "Ticks the brace lasts at levels 1, 2 and 3.", impact = "Higher values keep you braced longer.")
    long[] braceTicksByLevel = {40L, 60L, 80L};
    @ConfigDoc(value = "Least fall, in blocks, that counts as a dive.", impact = "Higher values need a deeper dive.")
    double diveBlocks = 4D;
    @ConfigDoc(value = "Knockback resistance while braced, from 0 to 1.", impact = "Higher values keep you planted.")
    double knockbackResistance = 0.6D;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
