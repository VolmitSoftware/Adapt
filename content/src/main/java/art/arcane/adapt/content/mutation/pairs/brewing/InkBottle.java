package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Set;

/**
 * Brewing leading Seaborne, third ability: a Blindness or Bottled Darkness splash of yours that lands in water spreads
 * like Ink Veil's cloud, wider than the splash, blinding every monster in it.
 */
public final class InkBottle extends PairAbility<InkBottle.Config> {
  private final CloudFields clouds = new CloudFields();
  private static final Set<Id> DARK = Set.of(Id.minecraft("blindness"), Id.minecraft("darkness"));
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id WATER = Id.minecraft("water");

  public InkBottle(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().widthByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().blindMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    Loc at = e.potion().location();
    if (thrower != null && getActiveLevel(thrower) > 0 && Brews.carries(e.effects(), DARK)
        && WATER.equals(at.world().blockAt(at).type())) {
      fire(thrower, null, at, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PotionSplashEvent e = context(PotionSplashEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    Loc at = e.potion().location();
    double radius = byLevel(getConfig().widthByLevel, use.level()) / 2D + getConfig().splashRadius;
    int ticks = (int) (byLevel(getConfig().blindMillisByLevel, use.level()) / 50L);
    int blinded = 0;
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef monster && entity.has(EntityTrait.MONSTER) && monster.location().distance(at) <= radius) {
        Brews.give(monster, EffectInstance.of(BLINDNESS, ticks, 0));
        blinded++;
      }
    }
    if (clouds.open(at, radius, ticks, Rgb.of(0x16161D), true).isEmpty()) {
      fx(at, FxPriority.COMBAT, FxKind.AESTHETIC, use.player())
          .particle(Particles.SQUID_INK, 40, radius / 2D, 1D, radius / 2D, 0.02D, 0D);
    }
    return blinded > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A dark splash of yours in water spreads into an ink cloud that blinds monsters.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much wider than the splash the ink spreads at levels 1, 2 and 3, in blocks.", impact = "Higher values blind a wider area.")
    double[] widthByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How long the ink blinds at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep monsters blind longer.")
    long[] blindMillisByLevel = {4_000L, 6_000L, 8_000L};
    @ConfigDoc(value = "Radius of a plain splash the ink grows from, in blocks.", impact = "Higher values start the ink wider.")
    double splashRadius = 4D;
  }
}
