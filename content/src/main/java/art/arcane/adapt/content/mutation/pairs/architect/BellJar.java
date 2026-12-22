package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PenRing;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Brewing, second ability: a splash or lingering potion you throw lands under a ring of stained
 * glass, three high and open at the top, that holds the mobs inside the splash. A lingering cloud under it keeps its
 * full radius and lasts longer; a harmful splash lands once more, at half duration, on every hostile still inside.
 */
public final class BellJar extends PairAbility<BellJar.Config> {
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "bell_jar");
  private final Map<UUID, Jar> jars = new ConcurrentHashMap<>();

  public BellJar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (Jar jar : List.copyOf(jars.values())) {
      fold(jar);
    }
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().standMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().cloudMultiplierByLevel, level), 1) + "x", 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    double radius = WitchsShelf.splashRadius(player, getConfig().splashRadius);
    Splash splash = new Splash(e.potion().location(), radius, e.effects(), e.item(), null);
    fire(player, null, splash.at(), false, splash);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    CloudPort clouds = CloudPort.current();
    double radius = clouds.available() ? clouds.radius(e.cloud()) : getConfig().cloudRadius;
    Splash splash = new Splash(e.potion().location(), radius, Brews.effects(e.item()), e.item(), e.cloud());
    fire(player, null, splash.at(), false, splash);
  }

  @Override
  public Outcome run(BlockUse use) {
    Splash splash = context(Splash.class);
    PlayerRef player = use.player();
    if (splash == null || splash.effects().isEmpty()) {
      return Outcome.MISSED;
    }
    Jar old = jars.remove(player.uuid());
    if (old != null) {
      fold(old);
    }
    Loc at = splash.at();
    double radius = fitted(player, at, splash.radius());
    if (radius < getConfig().minRadius) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int standTicks = ticks(byLevel(getConfig().standMillisByLevel, level));
    Rgb colour = BrewFx.color(splash.item());
    PenRing pen = PenRing.raise(terrain, this, player, at, radius, getConfig().height, glass(colour), standTicks,
        getConfig().playerGap);
    if (pen == null) {
      return Outcome.MISSED;
    }
    Jar jar = new Jar(player.uuid(), at, radius, colour, pen, splash.cloud());
    jars.put(player.uuid(), jar);
    if (splash.cloud() != null) {
      hold(splash.cloud(), byLevel(getConfig().cloudMultiplierByLevel, level));
    } else {
      List<EffectInstance> harmful = harmful(splash.effects());
      if (!harmful.isEmpty()) {
        AdaptApi.scheduler().runAt(at, () -> reapply(player, jar, harmful), ticks(getConfig().reapplyDelayMillis));
      }
    }
    AdaptApi.scheduler().runAt(at, () -> {
      if (jars.remove(jar.owner(), jar)) {
        fold(jar);
      }
    }, standTicks);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "architect.bell-jar.jars", 1);
    cue(at, new FxCue(ArchitectDeclarations.Cues.BELL_JAR, args(jar, false)), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .ring(Particles.dust(colour, 1F), radius, Math.min(32, pen.lease().cells().size()), 0.1D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 1F, 1.2F));
    return Outcome.QUIET;
  }

  /**
   * The ring radius that keeps every glass cell {@code playerGap} blocks from the thrower: the splash radius, or less
   * when the thrower stands near the splash.
   */
  private double fitted(PlayerRef player, Loc at, double radius) {
    if (!player.world().uid().equals(at.world().uid())) {
      return radius;
    }
    double dx = player.location().x() - at.x();
    double dz = player.location().z() - at.z();
    double distance = Math.sqrt((dx * dx) + (dz * dz));
    double keep = getConfig().playerGap + 0.5D;
    return distance >= radius + keep ? radius : Math.floor(distance - keep);
  }

  /** A lingering cloud under the jar stops shrinking and lasts {@code multiplier} times as long. */
  private static void hold(EntityRef cloud, double multiplier) {
    CloudPort clouds = CloudPort.current();
    if (!clouds.available()) {
      return;
    }
    clouds.setRadiusPerTick(cloud, 0D);
    clouds.setDurationTicks(cloud, (int) Math.round(clouds.durationTicks(cloud) * multiplier));
  }

  /** The splash's harmful lasting effects land again at half duration on every hostile still inside the jar. */
  private void reapply(PlayerRef player, Jar jar, List<EffectInstance> harmful) {
    if (!jar.pen().lease().live() || !player.isOnline()) {
      return;
    }
    Loc at = jar.center();
    double reach = jar.radius();
    for (EntityRef entity : at.world().nearbyEntities(at.position(), reach, getConfig().height, reach)) {
      if (!(entity instanceof LivingRef mob) || !inside(jar, mob.location()) || !WitchsShelf.hostile(mob)
          || Mutations.farmed(player, mob) || !TargetRules.harmable(this, player, mob)) {
        continue;
      }
      AdaptApi.scheduler().runEntity(mob, () -> {
        for (EffectInstance effect : harmful) {
          Brews.give(mob, Brews.stretched(effect, getConfig().reapplyShare));
        }
      });
    }
    addStat(player, "architect.bell-jar.reapplied", 1);
    cue(at, new FxCue(ArchitectDeclarations.Cues.BELL_JAR, FxArgs.builder(args(jar, false)).flag("again", true).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.dust(jar.colour(), 1F), 12, reach * 0.6D));
  }

  /** The glass lifts away: the cells clear and the mobs go free. A cloud it held shrinks away over what it has left. */
  private void fold(Jar jar) {
    jar.pen().close();
    EntityRef cloud = jar.cloud();
    CloudPort clouds = CloudPort.current();
    if (cloud != null && cloud.isValid() && clouds.available()) {
      int left = Math.max(1, clouds.durationTicks(cloud) - cloud.ticksLived());
      clouds.setRadiusPerTick(cloud, -clouds.radius(cloud) / left);
    }
    PlayerRef player = AdaptApi.platform().host().player(jar.owner());
    cue(jar.center(), new FxCue(ArchitectDeclarations.Cues.BELL_JAR, args(jar, true)), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .ring(Particles.dust(jar.colour(), 0.8F), jar.radius(), 16, 0.05D)
            .sound(Sounds.BLOCK_GLASS_BREAK, 0.6F, 1.3F));
  }

  private FxArgs args(Jar jar, boolean fold) {
    return FxArgs.builder().color("color", jar.colour()).number("radius", jar.radius()).integer("height", getConfig().height)
        .flag("fold", fold).build();
  }

  private static boolean inside(Jar jar, Loc at) {
    double dx = at.x() - jar.center().x();
    double dz = at.z() - jar.center().z();
    return at.world().uid().equals(jar.center().world().uid()) && Math.sqrt((dx * dx) + (dz * dz)) <= jar.radius();
  }

  private static List<EffectInstance> harmful(List<EffectInstance> effects) {
    List<EffectInstance> harmful = new ArrayList<>();
    for (EffectInstance effect : effects) {
      if (Brews.harmful(effect.type()) && !Brews.instant(effect.type())) {
        harmful.add(effect);
      }
    }
    return harmful;
  }

  /** The stained glass nearest the potion's colour. */
  static Id glass(@Nullable Rgb colour) {
    if (colour == null) {
      return TINTED_GLASS;
    }
    DyeColor nearest = DyeColor.WHITE;
    long best = Long.MAX_VALUE;
    for (DyeColor dye : DyeColor.values()) {
      long dr = dye.color().red() - colour.red();
      long dg = dye.color().green() - colour.green();
      long db = dye.color().blue() - colour.blue();
      long distance = (dr * dr) + (dg * dg) + (db * db);
      if (distance < best) {
        best = distance;
        nearest = dye;
      }
    }
    return Id.minecraft(nearest.id() + "_stained_glass");
  }

  private static int ticks(long millis) {
    return (int) Math.max(1L, millis / 50L);
  }

  /** Where a thrown potion broke, how far it reached, what it carries and the cloud it left, if lingering. */
  private record Splash(Loc at, double radius, List<EffectInstance> effects, ItemRef item, @Nullable EntityRef cloud) {
  }

  /** A standing jar: who threw it, where, how wide, its glass colour, the ring and the cloud it holds. */
  private record Jar(UUID owner, Loc center, double radius, Rgb colour, PenRing pen, @Nullable EntityRef cloud) {
  }

  @ConfigDescription("A potion you throw lands under a glass ring that keeps mobs inside the splash and holds a lingering cloud.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the glass stands and holds the mobs at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the pack in the brew longer.")
    long[] standMillisByLevel = {6_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "How many times as long a lingering cloud under the glass lasts at levels 1, 2 and 3.", impact = "Higher values keep clouds working longer.")
    double[] cloudMultiplierByLevel = {1.5D, 2.0D, 2.5D};
    @ConfigDoc(value = "Share of a harmful splash's duration it lands again with on hostiles still inside.", impact = "Higher values make the second dose stronger.")
    double reapplyShare = 0.5D;
    @ConfigDoc(value = "Time after the splash the harmful brew lands again, in milliseconds.", impact = "Lower values land the second dose sooner.")
    long reapplyDelayMillis = 3_000L;
    @ConfigDoc(value = "Splash radius in blocks before Witch's Shelf widens it.", impact = "Higher values raise wider rings.")
    double splashRadius = 4D;
    @ConfigDoc(value = "Ring radius for a lingering cloud when the server cannot read the cloud's size.", impact = "Higher values raise wider rings round clouds.")
    double cloudRadius = 3D;
    @ConfigDoc(value = "Glass height in blocks.", impact = "Higher values stop more jumping mobs.")
    int height = 3;
    @ConfigDoc(value = "Glass cells within this many blocks of any player stay open, and the ring shrinks to keep this far from the thrower.", impact = "Higher values keep the glass farther from players.")
    int playerGap = 2;
    @ConfigDoc(value = "Smallest ring radius worth raising when the thrower stands close.", impact = "Higher values skip jars thrown at your feet.")
    double minRadius = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
