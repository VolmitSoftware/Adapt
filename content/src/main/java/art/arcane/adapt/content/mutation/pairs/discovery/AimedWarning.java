package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.viewer.GlowColor;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery leading Blocking, second ability: shooters drawing on you glow through walls, and a shield raised within a
 * moment of the glow turns their first arrow back as Mirror Block does.
 */
public final class AimedWarning extends PairAbility<AimedWarning.Config> {
  private static final Rgb AIM = new Rgb(230, 40, 40);
  private static final GlowLayer LAYER = new GlowLayer(Id.adapt("glow/aimed_warning"), 450);
  private static final Set<Id> SHOOTERS = Set.of(Id.minecraft("skeleton"), Id.minecraft("stray"), Id.minecraft("bogged"),
      Id.minecraft("pillager"), Id.minecraft("piglin"), Id.minecraft("drowned"), Id.minecraft("illusioner"));

  private final Map<UUID, Map<UUID, Long>> warned = playerState();
  private final Map<UUID, Long> raised = playerState();
  private final BlockingMirror mirror = new BlockingMirror(this, "aimed-warning-damage-factor", (PlayerRef defender,
      BlockingMirror.Reflection reflection) -> {
  });

  public AimedWarning(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(reach(level), 0), 1);
    statLore(v, Format.duration(raiseMillis(level), 2), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    super.onRuntimeActivated();
    mirror.activate();
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> watch(player));
      }
    }
  }

  private void watch(PlayerRef player) {
    int level = getActiveLevel(player);
    Map<UUID, Long> marks = warned.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    ViewerGlowPort glow = ViewerGlowPort.current();
    if (level <= 0) {
      marks.clear();
      return;
    }
    double reach = reach(level);
    int found = 0;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (found >= getConfig().maxShooters || !(entity instanceof MobRef mob) || !SHOOTERS.contains(mob.type())) {
        continue;
      }
      boolean aiming = mob.target() != null && mob.target().uuid().equals(player.uuid());
      if (aiming && !marks.containsKey(mob.uuid())) {
        marks.put(mob.uuid(), System.currentTimeMillis());
        if (!MarkViews.entity(getId().toString(), mob.uuid().toString(), player, mob, AIM, 0)) {
          glow.set(LAYER, mob, player, GlowColor.RED);
        }
        found++;
      } else if (!aiming && marks.remove(mob.uuid()) != null) {
        MarkViews.clearViewerKey(getId().toString(), mob.uuid().toString(), player.uuid());
        glow.unset(LAYER, mob.uuid(), mob.entityId(), player);
      }
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.startsItemUse() && BlockingShields.isShield(player.inventory().hand(e.hand() == null ? Hand.MAIN_HAND : e.hand()))
        && !warned.isEmpty()) {
      raised.put(player.uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef arrow)
        || !(arrow.shooter() instanceof MobRef shooter) || BlockingMirror.reflected(arrow)) {
      return;
    }
    Map<UUID, Long> marks = warned.get(player.uuid());
    Long glowedAt = marks == null ? null : marks.remove(shooter.uuid());
    Long raisedAt = raised.get(player.uuid());
    int level = getActiveLevel(player);
    if (glowedAt == null || raisedAt == null || level <= 0 || !player.isBlocking()
        || raisedAt < glowedAt || raisedAt - glowedAt > raiseMillis(level)) {
      return;
    }
    fire(player, shooter, null, false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    warned.remove(e.player().uuid());
    raised.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(e.damager() instanceof ProjectileRef arrow) || !mirror.accepting()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    if (!mirror.reflect(player, arrow, new BlockingMirror.Shot(getConfig().returnSpeed, 1D, 0L, 0.01D, 1.5D))) {
      return Outcome.MISSED;
    }
    e.setCancelled(true);
    if (use.target() != null) {
      MarkViews.clearViewerKey(getId().toString(), use.target().uuid().toString(), player.uuid());
      ViewerGlowPort.current().unset(LAYER, use.target().uuid(), use.target().entityId(), player);
    }
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    mirror.close();
    super.unregister();
  }

  double reach(int level) {
    return Math.max(1D, byLevel(getConfig().reachByLevel, level));
  }

  long raiseMillis(int level) {
    return Math.max(0L, byLevel(getConfig().raiseMillisByLevel, level));
  }

  @ConfigDescription("Shooters aiming at you glow, and a shield raised in time turns their first arrow back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the warning at levels 1, 2 and 3, in blocks.", impact = "Higher values warn of shooters farther away.")
    double[] reachByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Time after the glow to raise the shield at levels 1, 2 and 3, in milliseconds.", impact = "Higher values forgive slower reactions.")
    long[] raiseMillisByLevel = {500L, 750L, 1000L};
    @ConfigDoc(value = "Speed of the returned arrow as a share of its incoming speed.", impact = "Higher values send it back harder.")
    double returnSpeed = 1D;
    @ConfigDoc(value = "Most new shooters marked per scan.", impact = "Lower values bound the glow work.")
    int maxShooters = 8;
  }
}
