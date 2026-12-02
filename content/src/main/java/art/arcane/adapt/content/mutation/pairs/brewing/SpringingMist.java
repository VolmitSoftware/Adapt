package art.arcane.adapt.content.mutation.pairs.brewing;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsRubberSoul;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Kinetics, second ability: you and your teammates landing inside a lingering cloud you threw bounce
 * as with Rubber Soul and take no fall damage there. The cloud counts at its starting 3-block radius for its life.
 */
public final class SpringingMist extends PairAbility<SpringingMist.Config> {
  private static final double RADIUS = 3D;
  private static final double GRAVITY = 0.08D;
  private static final double MAX_BOUNCE = 1.6D;
  private static final int MAX_CLOUDS = 64;
  private static final int FIELD_TICKS = 600;
  private final Map<UUID, Mist> mists = new ConcurrentHashMap<>();
  private final CloudFields clouds = new CloudFields();

  public SpringingMist(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bounceShareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    if (e.isCancelled() || !(e.potion().shooter() instanceof PlayerRef thrower) || getActiveLevel(thrower) <= 0) {
      return;
    }
    mists.values().removeIf((Mist mist) -> !mist.cloud().isValid());
    if (mists.size() < MAX_CLOUDS) {
      mists.put(e.cloud().uuid(), new Mist(e.cloud(), thrower.uuid(), getActiveLevel(thrower)));
      clouds.openMoving(e.cloud().location(), RADIUS, FIELD_TICKS, Rgb.of(0x7FD37A),
          BrewingDeclarations.SPRINGING_MIST,
          Map.of("bounce", MAX_BOUNCE * byLevel(getConfig().bounceShareByLevel, getActiveLevel(thrower))));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || mists.isEmpty() || e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Mist mist = mistAt(player);
    if (mist == null) {
      return;
    }
    e.setCancelled(true);
    PlayerRef owner = AdaptApi.platform().host().player(mist.owner());
    if (owner != null) {
      fire(owner, null, player.location(), false, new Landing(player, mist, player.fallDistance()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Landing landing = context(Landing.class);
    if (landing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = landing.player();
    double bounciness = rubberSoul(player);
    double lift = Math.min(MAX_BOUNCE, Math.sqrt(2D * GRAVITY * Math.max(1D, landing.fallen()))
        * bounciness * byLevel(getConfig().bounceShareByLevel, landing.mist().level()));
    if (!clouds.moves(player)) {
      Vec3 motion = player.velocity();
      player.setVelocity(new Vec3(motion.x(), Math.max(motion.y(), lift), motion.z()));
    }
    cue(player.location(), new FxCue(BrewingDeclarations.Cues.MIST_BOUNCE, FxArgs.builder().number("lift", lift).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.ITEM_SLIME, 8, 0.3D, 0.1D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  private Mist mistAt(PlayerRef player) {
    Loc at = player.location();
    for (Mist mist : mists.values()) {
      EntityRef cloud = mist.cloud();
      if (!cloud.isValid() || !cloud.location().sameWorld(at)) {
        continue;
      }
      boolean inside = Math.abs(at.y() - cloud.location().y()) <= 2D
          && Math.hypot(at.x() - cloud.location().x(), at.z() - cloud.location().z()) <= RADIUS;
      PlayerRef owner = inside ? AdaptApi.platform().host().player(mist.owner()) : null;
      if (owner != null && (owner.uuid().equals(player.uuid()) || owner.isOnTeamWith(player))) {
        return mist;
      }
    }
    return null;
  }

  private double rubberSoul(PlayerRef player) {
    KineticsRubberSoul soul = PairAbility.owned(KineticsRubberSoul.ID, KineticsRubberSoul.class);
    if (soul == null || !soul.isEnabled()) {
      return getConfig().fallbackBounciness;
    }
    return Math.max(getConfig().fallbackBounciness, soul.getBounciness(Math.max(1, Brews.parentLevel(soul, player))));
  }

  private record Mist(EntityRef cloud, UUID owner, int level) {
  }

  private record Landing(PlayerRef player, Mist mist, float fallen) {
  }

  @ConfigDescription("You and your teammates bounce and take no fall damage in lingering clouds you threw.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Rubber Soul's bounce at levels 1, 2 and 3.", impact = "Higher values bounce higher.")
    double[] bounceShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Least bounce used, and the bounce when Rubber Soul is disabled.", impact = "Higher values always bounce higher.")
    double fallbackBounciness = 0.5D;
  }
}
