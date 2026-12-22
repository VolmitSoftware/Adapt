package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.ProjectileSnapshot;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Brewing, first ability: a sneak-thrown splash or lingering potion breaks where the crosshair lands,
 * within sight and range. Its effects then sort by creature: harm lands on foes, help on everyone else.
 */
public final class TruePour extends PairAbility<TruePour.Config> {
  private static final Id CUE = Id.adapt("rift/true_pour");
  private static final Id ICON = Id.minecraft("splash_potion");
  private static final Set<Id> THROWN = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"));
  private static final DataKey<Boolean> POURED = DataKey.adapt("rift_true_pour", DataCodecs.BOOLEAN);
  private static final double AIM_SIZE = 0.3D;
  private static final double BACK_OFF = 0.15D;
  private static final double PUSH = 0.35D;
  private static final int CLOUD_ROUND_TICKS = 20;
  private static final int CLOUD_DIVISOR = 4;

  private final Map<UUID, Long> tellUntil = new ConcurrentHashMap<>();
  private final Map<UUID, Map<UUID, Long>> cloudRounds = new ConcurrentHashMap<>();

  public TruePour(MutationSlot slot) {
    super(slot, Config.class, ICON);
  }

  @Override
  public void unregister() {
    tellUntil.clear();
    cloudRounds.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  /** A sneaking player's thrown bottle: when a point is in sight it is called off and thrown again at that point. */
  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef potion = e.projectile();
    if (e.isCancelled() || !THROWN.contains(potion.type()) || !(potion.shooter() instanceof PlayerRef player)
        || !player.isSneaking() || potion.data().has(POURED) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileLaunchEvent e = context(ProjectileLaunchEvent.class);
    PlayerRef player = use.player();
    ProjectileSnapshot snapshot = e == null ? null : e.projectile().snapshot();
    Loc at = snapshot == null ? null : aim(player, byLevel(getConfig().rangeByLevel, use.level()));
    if (at == null) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().millis();
    boolean tell = !playersNear(player, at).isEmpty();
    if (tell && tellUntil.getOrDefault(player.uuid(), 0L) > now) {
      return Outcome.MISSED;
    }
    int delay = tell ? getConfig().playerTellTicks : 0;
    if (tell) {
      tellUntil.put(player.uuid(), now + getConfig().playerSpacingMillis);
      cue(at, new FxCue(CUE, FxArgs.builder().flag("warn", true).number("radius", getConfig().splashRadius).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
            fx.ring(Particles.REVERSE_PORTAL, getConfig().splashRadius, 24, 0.1D);
            RiftCues.ringRig(this, at, player, 0.5D, getConfig().splashRadius);
          });
    }
    e.setCancelled(true);
    Vec3 push = at.direction().multiply(PUSH);
    Rgb color = BrewFx.color(snapshot.item());
    AdaptApi.scheduler().runAt(at, () -> {
      if (!player.isOnline()) {
        return;
      }
      snapshot.spawn(at, push, player, (ProjectileRef copy) -> copy.data().set(POURED, true));
      cue(at, new FxCue(CUE, FxArgs.builder().color("color", color).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
          player, (FxEmitter fx) -> fx.burst(Particles.REVERSE_PORTAL, 8, 0.4D));
    }, delay);
    cue(RiftFidelity.hand(player), new FxCue(CUE, FxArgs.builder().flag("hand", true).color("color", color).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.REVERSE_PORTAL, 4, 0.2D));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.INSTANT;
  }

  /** The point under the crosshair within {@code range}: the first block or creature in sight, nudged into the air. */
  private @org.jetbrains.annotations.Nullable Loc aim(PlayerRef player, double range) {
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction();
    RayHit hit = eye.world().rayTrace(eye.position(), look, range, false, AIM_SIZE,
        (EntityRef entity) -> entity instanceof LivingRef living && !living.uuid().equals(player.uuid())
            && living.isValid() && !living.isDead());
    if (hit == null) {
      return null;
    }
    if (hit.entity() != null) {
      Loc body = hit.entity().location();
      return body.add(0D, hit.entity().height() * 0.5D, 0D).withRotation(eye.yaw(), eye.pitch());
    }
    return Loc.of(eye.world(), hit.position().subtract(look.multiply(BACK_OFF))).withRotation(eye.yaw(), eye.pitch());
  }

  /** Players the thrower may fight within the splash of {@code at}. */
  private List<PlayerRef> playersNear(PlayerRef player, Loc at) {
    return RiftArrivals.nearest(at, getConfig().splashRadius, getConfig().maxTargets, PlayerRef.class,
        (PlayerRef other) -> !other.uuid().equals(player.uuid()) && canPVP(player, other.location())
            && TargetRules.harmable(this, player, other));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PotionSplashEvent e) {
    if (e.isCancelled() || !e.potion().data().has(POURED) || !(e.potion().shooter() instanceof PlayerRef player)) {
      return;
    }
    e.setCancelled(true);
    Loc at = e.potion().location();
    for (LivingRef target : e.affected().keySet()) {
      for (EffectInstance effect : e.effects()) {
        PourSorting.apply(this, player, target, effect, at, 1);
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(LingeringPotionSplashEvent e) {
    if (!e.isCancelled() && e.potion().data().has(POURED)) {
      e.cloud().data().set(POURED, true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(AreaEffectCloudApplyEvent e) {
    EntityRef cloud = e.cloud();
    if (e.isCancelled() || !cloud.data().has(POURED) || !(e.source() instanceof PlayerRef player)) {
      return;
    }
    e.setCancelled(true);
    long tick = AdaptApi.clock().tick();
    Map<UUID, Long> rounds = cloudRounds.computeIfAbsent(cloud.uuid(), (UUID id) -> new HashMap<>());
    List<EffectInstance> effects = new ArrayList<>();
    if (e.basePotion() != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(e.basePotion()));
    }
    effects.addAll(e.customEffects());
    for (LivingRef target : e.affected()) {
      Long last = rounds.get(target.uuid());
      if (last != null && tick - last < CLOUD_ROUND_TICKS) {
        continue;
      }
      rounds.put(target.uuid(), tick);
      for (EffectInstance effect : effects) {
        PourSorting.apply(this, player, target, effect, cloud.location(), CLOUD_DIVISOR);
      }
    }
    cloudRounds.keySet().removeIf((UUID id) -> !id.equals(cloud.uuid()) && cloudRounds.get(id).isEmpty());
  }

  @ConfigDescription("A sneak-thrown splash or lingering potion breaks where you aim and sorts its effects between foes and friends.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the bottle can be sent, at levels 1, 2 and 3.", impact = "Higher values break the bottle farther away.")
    double[] rangeByLevel = {24D, 36D, 48D};
    @ConfigDoc(value = "Blocks round the break point that count as the splash when looking for players.", impact = "Higher values give players farther from the break a warning.")
    double splashRadius = 4D;
    @ConfigDoc(value = "Ticks a visible rift ring shows before a bottle breaks near a player you may fight.", impact = "Higher values give that player longer to step out.")
    int playerTellTicks = 15;
    @ConfigDoc(value = "Milliseconds before the next throw near a player after one that gave a warning.", impact = "Higher values slow repeated throws at players.")
    long playerSpacingMillis = 4_000L;
    @ConfigDoc(value = "Most players looked for round the break point.", impact = "Higher values scan more players per throw.")
    int maxTargets = 16;

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
