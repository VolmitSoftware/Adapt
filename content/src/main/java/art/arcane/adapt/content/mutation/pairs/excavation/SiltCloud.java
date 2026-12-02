package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Excavation leading Seaborne, second ability: digging sand or mud under water stirs up silt that blinds the monsters
 * around you, as Ink Veil does.
 */
public final class SiltCloud extends PairAbility<SiltCloud.Config> {
  private static final Rgb SILT = new Rgb(112, 98, 74);
  private static final Id BLINDNESS = Id.minecraft("blindness");

  public SiltCloud(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().blindTicksByLevel, level) * 50D, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (Digging.shovelDig(e) && Digging.is(e.block().type(), "sand", "red_sand", "mud", "gravel")
        && (player.isInWater() || DryDig.wet(e.block())) && getActiveLevel(player) > 0) {
      fire(player, null, e.block().center(), false);
    }
  }

  /** A murky water volume that blocks sight while it lasts, opened where hostiles are near; false elsewhere. */
  private boolean murk(PlayerRef player, Loc at, double radius, int ticks) {
    FieldPort fields = FieldPort.current();
    if (!fields.available()) {
      return false;
    }
    boolean hostile = false;
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef living && Digging.hostile(living) && canDamageTarget(player, living)) {
        hostile = true;
        break;
      }
    }
    if (!hostile || StealthFx.openSmoke(this, at, FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, radius)
        .shape(FieldSpec.Shape.SPHERE, radius).lifetimeTicks(ticks).owner(player).blocksSight(), radius, ticks,
        StealthFx.smokeTint(SILT), player).isEmpty()) {
      return false;
    }
    ExcavationFidelity.cue(this, at, "silt_cloud", FxArgs.EMPTY, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
        });
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc at = player.location();
    double radius = getConfig().radius;
    int ticks = byLevel(getConfig().blindTicksByLevel, use.level());
    if (murk(player, at, radius, ticks)) {
      return Outcome.INSTANT;
    }
    int blinded = 0;
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (blinded >= getConfig().maxTargets) {
        break;
      }
      if (entity instanceof LivingRef living && Digging.hostile(living) && canDamageTarget(player, living)) {
        living.addEffect(EffectInstance.of(BLINDNESS, ticks, 0));
        blinded++;
      }
    }
    if (blinded <= 0) {
      return Outcome.MISSED;
    }
    fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, player).particle(Particles.SQUID_INK, 30, 0, 0.5D, 0, 1.5D, 0.05D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Shoveling sand or mud under water blinds the monsters around you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blindness on nearby monsters at levels 1, 2 and 3, in ticks.", impact = "Higher values blind them longer.")
    int[] blindTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Blocks around you the silt reaches.", impact = "Higher values blind more of the water.")
    double radius = 6D;
    @ConfigDoc(value = "Most monsters one cloud blinds.", impact = "Higher values blind more of a crowd.")
    int maxTargets = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
