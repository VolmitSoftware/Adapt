package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Brewing leading Seaborne, third ability: a harmful splash of yours that breaks in or beside water spreads
 * like Ink Veil's cloud, wider than the splash, blinding every monster in it.
 */
public final class InkBottle extends PairAbility<InkBottle.Config> {
  private final CloudFields clouds = new CloudFields();
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id WATER = Id.minecraft("water");
  private static final Rgb INK = Rgb.of(0x16161D);
  /** Shell alpha of the ink cloud: thin, so the monsters it blinds stay in the thrower's sight. */
  private static final double INK_ALPHA = 0.25D;
  /** Height of the water's surface above the top water block's floor. */
  private static final double SURFACE = 0.9D;
  private static final double MIN_SHEET = 0.8D;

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
    if (thrower != null && getActiveLevel(thrower) > 0 && Brews.anyHarmful(e.effects()) && besideWater(at)) {
      fire(thrower, null, at, false, e);
    }
  }

  private static boolean besideWater(Loc at) {
    BlockPos center = at.blockPos();
    for (int dx = -1; dx <= 1; dx++) {
      for (int dy = -1; dy <= 1; dy++) {
        for (int dz = -1; dz <= 1; dz++) {
          if (WATER.equals(at.world().blockAt(center.offset(dx, dy, dz)).type())) {
            return true;
          }
        }
      }
    }
    return false;
  }

  /** The water surface of the water column nearest {@code at} within one block; null when none is there. */
  static Loc sheetCentre(Loc at) {
    BlockPos center = at.blockPos();
    BlockPos best = null;
    double nearest = Double.MAX_VALUE;
    for (int dx = -1; dx <= 1; dx++) {
      for (int dy = -1; dy <= 1; dy++) {
        for (int dz = -1; dz <= 1; dz++) {
          BlockPos pos = center.offset(dx, dy, dz);
          double reach = Math.pow(pos.x() + 0.5D - at.x(), 2D) + Math.pow(pos.y() + 0.5D - at.y(), 2D)
              + Math.pow(pos.z() + 0.5D - at.z(), 2D);
          if (reach < nearest && WATER.equals(at.world().blockAt(pos).type())) {
            nearest = reach;
            best = pos;
          }
        }
      }
    }
    if (best == null) {
      return null;
    }
    BlockPos top = best;
    while (WATER.equals(at.world().blockAt(top.offset(0, 1, 0)).type()) && top.y() < best.y() + 16) {
      top = top.offset(0, 1, 0);
    }
    return at.withPosition(new Vec3(top.x() + 0.5D, top.y() + SURFACE, top.z() + 0.5D));
  }

  /** How far the ink sheet spreads from {@code sheet}: {@code radius}, cut short at the nearest column that is not water at the surface. */
  static double sheetRadius(Loc sheet, double radius) {
    BlockPos center = sheet.blockPos();
    int reach = (int) Math.ceil(radius);
    double limit = radius;
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance <= limit && distance > 0D && !WATER.equals(sheet.world().blockAt(center.offset(dx, 0, dz)).type())) {
          limit = distance;
        }
      }
    }
    return Math.max(MIN_SHEET, limit);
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
    clouds.open(at, radius, ticks, AdaptIds.Cues.BREWING_BREW_CLOUD, INK, INK_ALPHA, true);
    Loc sheet = sheetCentre(at);
    if (sheet != null) {
      double sheetRadius = sheetRadius(sheet, radius);
      cue(sheet, new FxCue(BrewingDeclarations.Cues.INK_SPREAD,
              FxArgs.builder().number("radius", sheetRadius).integer("ticks", ticks).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> {
            fallback.particle(Particles.SQUID_INK, 30, 0D, 0D, 0D, sheetRadius / 2D, 0.02D);
            fallback.particle(Particles.SPLASH, 8, 0D, 0.1D, 0D, 0.4D, 0.1D);
          });
    }
    return blinded > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("A harmful splash of yours in or beside water spreads into an ink cloud that blinds monsters.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much wider than the splash the ink spreads at levels 1, 2 and 3, in blocks.", impact = "Higher values blind a wider area.")
    double[] widthByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How long the ink blinds at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep monsters blind longer.")
    long[] blindMillisByLevel = {4_000L, 6_000L, 8_000L};
    @ConfigDoc(value = "Radius of a plain splash the ink grows from, in blocks.", impact = "Higher values start the ink wider.")
    double splashRadius = 4D;
  }
}
