package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Chronos leading Discovery, first ability: a melee hit from a species you have studied in Field Notes is held for a
 * moment while its ghost swing shows, and lands only if you are still in that mob's reach and sight. Studied creepers
 * burn a longer fuse and show their blast ring, and studied archers show their shot line as they draw.
 */
public final class ForeseenBlow extends PairAbility<ForeseenBlow.Config> {
  static final Id CUE = Id.adapt("chronos/foreseen_blow");
  private static final Id NO_DAMAGE = Id.minecraft("entity.player.attack.nodamage");

  private final Map<UUID, AtomicInteger> held = new ConcurrentHashMap<>();
  private final Set<UUID> replaying = ConcurrentHashMap.newKeySet();
  private final Map<UUID, TaskHandle> watches = new ConcurrentHashMap<>();
  private final Map<UUID, Fused> fused = new ConcurrentHashMap<>();
  private final Map<UUID, Long> drawing = new ConcurrentHashMap<>();

  public ForeseenBlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("zombie_head"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().killsByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 2), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || e.damage() <= 0D
        || !(e.entity() instanceof PlayerRef player) || replaying.contains(player.uuid())
        || !(e.damager() instanceof LivingRef mob) || mob instanceof PlayerRef || !mob.equals(e.causingEntity())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !studied(player, mob, level)) {
      return;
    }
    fire(player, mob, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null || !(use.target() instanceof LivingRef mob)) {
      return Outcome.MISSED;
    }
    AtomicInteger count = held.computeIfAbsent(player.uuid(), (UUID unused) -> new AtomicInteger());
    if (count.incrementAndGet() > getConfig().maxHeld) {
      count.decrementAndGet();
      return Outcome.MISSED;
    }
    double amount = e.damage();
    long ticks = Math.max(1L, byLevel(getConfig().holdMillisByLevel, use.level()) / 50L);
    e.setCancelled(true);
    FxAttach ghost = ghostSwing(player, mob, (int) ticks);
    boolean scheduled = AdaptApi.scheduler().runEntity(player, () -> land(player, mob, amount, e, ghost), ticks,
        () -> release(player, ghost));
    if (!scheduled) {
      release(player, ghost);
      e.setCancelled(false);
      return Outcome.MISSED;
    }
    return Outcome.QUIET;
  }

  /** The held blow comes due: it lands from its own source only while the holder stands in the mob's reach and sight. */
  private void land(PlayerRef player, LivingRef mob, double amount, EntityDamageByEntityEvent e, FxAttach ghost) {
    release(player, ghost);
    if (!player.isOnline() || player.isDead()) {
      return;
    }
    if (inReach(mob, player)) {
      replaying.add(player.uuid());
      try {
        e.replay(player, amount);
      } finally {
        replaying.remove(player.uuid());
      }
      return;
    }
    fx(player.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.FUNCTIONAL, player).only(player)
        .particle(Particles.dust(SkillMaterial.DISCOVERY_GLINT, 0.6F), 2, 0D, 0D, 0D, 0.2D, 0D)
        .sound(NO_DAMAGE, 0.6F, 1F);
  }

  private void release(PlayerRef player, FxAttach ghost) {
    ghost.end();
    AtomicInteger count = held.get(player.uuid());
    if (count != null && count.decrementAndGet() <= 0) {
      held.remove(player.uuid(), count);
    }
  }

  /** Whether the mob could still strike the player: alive, same world, in sight, its reach box touching the player. */
  boolean inReach(LivingRef mob, PlayerRef player) {
    if (!mob.isValid() || mob.isDead() || !mob.location().sameWorld(player.location()) || !mob.hasLineOfSight(player)) {
      return false;
    }
    Box box = mob.boundingBox();
    double reach = getConfig().reachMarginBlocks;
    Box attack = new Box(box.minX() - reach, box.minY(), box.minZ() - reach, box.maxX() + reach, box.maxY(),
        box.maxZ() + reach);
    return attack.overlaps(player.boundingBox());
  }

  /** The mob's next swing, drawn ahead of it for the holder alone. */
  private FxAttach ghostSwing(PlayerRef player, LivingRef mob, int ticks) {
    FxAttach ghost = Fx.attachOwn(this, player, new FxCue(CUE, FxArgs.builder().entity("mob", mob.uuid())
        .number("reach", mob.width() * 0.5D + getConfig().reachMarginBlocks).integer("ticks", ticks).build()),
        FxKind.FUNCTIONAL);
    if (!ghost.active()) {
      Vec3 toward = player.location().position().subtract(mob.location().position()).withY(0D);
      double yaw = Math.atan2(toward.z(), toward.x());
      fx(mob.location(), FxPriority.COMBAT, FxKind.FUNCTIONAL, player).only(player)
          .arc(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.5F), mob.width() * 0.5D + getConfig().reachMarginBlocks, 7,
              yaw - 0.8D, 1.6D, mob.height() * 0.6D)
          .sound(Sounds.BLOCK_LEVER_CLICK, 0.3F, 1.4F);
    }
    return ghost;
  }

  boolean studied(PlayerRef player, LivingRef mob, int level) {
    return !mob.has(EntityTrait.BOSS) && !getConfig().excluded.contains(mob.type().toString())
        && DiscoveryFieldNotes.kills(player, mob.type()) >= byLevel(getConfig().killsByLevel, level);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (watches.containsKey(player.uuid()) || getActiveLevel(player) <= 0) {
      return;
    }
    long period = Math.max(1L, getConfig().watchPeriodTicks);
    UUID id = player.uuid();
    TaskHandle task = AdaptApi.scheduler().repeatEntity(player, () -> watch(player), period, period,
        () -> watches.remove(id));
    if (task != null) {
      watches.put(id, task);
    }
  }

  /** Reads the studied creepers and archers around the holder that have them as their target. */
  void watch(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isOnline()) {
      stopWatch(player.uuid());
      return;
    }
    double radius = getConfig().watchRadius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (!(entity instanceof MobRef mob) || !player.equals(mob.target()) || !studied(player, mob, level)) {
        continue;
      }
      String type = mob.type().toString();
      if (getConfig().creepers.contains(type)) {
        creeper(player, mob);
      } else if (getConfig().archers.contains(type)) {
        archer(player, mob);
      }
    }
    for (Map.Entry<UUID, Fused> entry : List.copyOf(fused.entrySet())) {
      MobRef creeper = entry.getValue().creeper();
      if (entry.getValue().holder().equals(player.uuid())
          && (!creeper.isValid() || creeper.isDead() || !player.equals(creeper.target()))) {
        creeper.setMaxFuse(getConfig().vanillaFuseTicks);
        fused.remove(entry.getKey());
      }
    }
    long stale = AdaptApi.clock().tick() - getConfig().shotLineTicks * 4L;
    drawing.values().removeIf((Long at) -> at < stale);
  }

  private void creeper(PlayerRef player, MobRef creeper) {
    if (fused.putIfAbsent(creeper.uuid(), new Fused(creeper, player.uuid())) == null) {
      creeper.setMaxFuse(getConfig().vanillaFuseTicks + getConfig().extraFuseTicks);
    }
    if (creeper.location().distance(player.location()) <= getConfig().ringShownWithinBlocks) {
      fx(creeper.location(), FxPriority.COMBAT, FxKind.FUNCTIONAL, player).only(player)
          .ring(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.6F), getConfig().blastRadius, 28, 0.1D);
    }
  }

  private void archer(PlayerRef player, MobRef archer) {
    if (archer.activeItem().isEmpty()) {
      drawing.remove(archer.uuid());
      return;
    }
    if (drawing.putIfAbsent(archer.uuid(), AdaptApi.clock().tick()) != null) {
      return;
    }
    Loc from = archer.eyeLocation();
    Loc to = player.location().add(0D, player.height() * 0.6D, 0D);
    int ticks = getConfig().shotLineTicks;
    if (!ChronosFidelity.line(player, "foreseen-shot-" + archer.uuid(), from, to, SkillMaterial.CHRONOS_SAND, ticks)) {
      fx(from, FxPriority.COMBAT, FxKind.FUNCTIONAL, player).only(player)
          .line(Particles.dust(SkillMaterial.CHRONOS_SAND, 0.4F), to.x(), to.y(), to.z(), 16);
    }
  }

  private void stopWatch(UUID player) {
    TaskHandle task = watches.remove(player);
    if (task != null) {
      task.cancel();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    stopWatch(e.player().uuid());
    held.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    for (UUID player : List.copyOf(watches.keySet())) {
      stopWatch(player);
    }
    for (Fused entry : fused.values()) {
      if (entry.creeper().isValid()) {
        entry.creeper().setMaxFuse(getConfig().vanillaFuseTicks);
      }
    }
    fused.clear();
    drawing.clear();
    held.clear();
    super.unregister();
  }

  private record Fused(MobRef creeper, UUID holder) {
  }

  @ConfigDescription("Species you have studied show their attacks a moment early; step out of reach and the blow misses.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Field Notes kills of a species needed at levels 1, 2 and 3.", impact = "Lower values foresee more species sooner.")
    int[] killsByLevel = {5, 3, 1};
    @ConfigDoc(value = "How long a blow is held before it lands at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to step away.")
    long[] holdMillisByLevel = {500L, 600L, 750L};
    @ConfigDoc(value = "Most blows held for one player at once.", impact = "Higher values let a crowd's blows all be dodged.")
    int maxHeld = 6;
    @ConfigDoc(value = "How far past its body a mob reaches, in blocks.", impact = "Higher values make the blow harder to step out of.")
    double reachMarginBlocks = 0.83D;
    @ConfigDoc(value = "Mob types never foreseen, besides bosses.", impact = "Add types whose blows should always land.")
    List<String> excluded = List.of("minecraft:wither", "minecraft:ender_dragon", "minecraft:warden", "minecraft:elder_guardian");
    @ConfigDoc(value = "Creeper types whose fuse is lengthened and blast ring shown.", impact = "Add modded creepers here.")
    List<String> creepers = List.of("minecraft:creeper");
    @ConfigDoc(value = "Archer types whose shot line shows as they draw.", impact = "Add modded archers here.")
    List<String> archers = List.of("minecraft:skeleton", "minecraft:stray", "minecraft:bogged", "minecraft:pillager");
    @ConfigDoc(value = "A creeper's own fuse in ticks.", impact = "Match the server's creeper fuse.")
    int vanillaFuseTicks = 30;
    @ConfigDoc(value = "Ticks added to a studied creeper's fuse while it targets you.", impact = "Higher values give more time to get clear.")
    int extraFuseTicks = 20;
    @ConfigDoc(value = "Radius of the blast ring shown under a studied creeper, in blocks.", impact = "Match the creeper's blast.")
    double blastRadius = 3D;
    @ConfigDoc(value = "How close a studied creeper must be before its ring shows, in blocks.", impact = "Higher values show the ring earlier.")
    double ringShownWithinBlocks = 3.5D;
    @ConfigDoc(value = "How long an archer's shot line shows, in ticks.", impact = "Higher values keep the line up longer.")
    int shotLineTicks = 20;
    @ConfigDoc(value = "Radius around you searched for creepers and archers, in blocks.", impact = "Higher values warn about farther mobs at a small cost.")
    double watchRadius = 24D;
    @ConfigDoc(value = "Ticks between reads of the creepers and archers around you.", impact = "Lower values warn sooner at a small cost.")
    long watchPeriodTicks = 4L;
  }
}
