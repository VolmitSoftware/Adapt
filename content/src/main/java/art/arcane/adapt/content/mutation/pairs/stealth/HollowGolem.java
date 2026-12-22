package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthVeil;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.discovery.PairGolems;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDismountEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Golemancy, first ability: sneak and right-click one of your own golems with an empty hand to ride
 * inside it, hidden from every creature. The golem keeps to its own orders and you take half of what hurts it. Sneak
 * again, or let the ride run out, and an iron creak later you step out behind what the golem faces, veiled, with a Death
 * Mark opening on it while the golem pulls every creature nearby onto itself.
 */
public final class HollowGolem extends PairAbility<HollowGolem.Config> {
  static final Id CUE = StealthDeclarations.cue("hollow_golem");
  static final Id RIDE_CUE = StealthDeclarations.cue("hollow_ride");
  static final int PHASE_ENTER = 0;
  static final int PHASE_CREAK = 1;
  static final int PHASE_EXIT = 2;
  private static final Id SHARED_DAMAGE = Id.minecraft("generic");
  private static final int SCAN_RADIUS = 24;
  private static final long TICK_MILLIS = 50L;

  private final Map<UUID, Ride> rides = new ConcurrentHashMap<>();
  private final Map<UUID, UUID> golemRiders = new ConcurrentHashMap<>();
  private final Map<UUID, Long> veiledUntil = new ConcurrentHashMap<>();
  private Subscription detection = Subscription.NONE;

  public HollowGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
    setInterval(250L);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().rideMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().damageShare, 0), 2);
    statLore(v, Format.duration(getConfig().exitVeilTicks * TICK_MILLIS, 0), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    detection = StealthCore.contributeDetection(getId(), (PlayerRef player, MobRef mob) -> hidden(player) ? 0D : 1D);
  }

  /** Whether {@code player} rides inside a golem or is inside the veil of the step out. */
  boolean hidden(PlayerRef player) {
    if (rides.containsKey(player.uuid())) {
      return true;
    }
    Long until = veiledUntil.get(player.uuid());
    return until != null && until > AdaptApi.clock().millis();
  }

  /** Whether {@code player} rides inside a golem now; read by the tests. */
  boolean riding(UUID player) {
    return rides.containsKey(player);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || e.hand() != Hand.MAIN_HAND || !player.isSneaking()
        || rides.containsKey(player.uuid()) || getActiveLevel(player) <= 0 || !emptyHand(player)) {
      return;
    }
    GolemHandle golem = PairGolems.of(e.clicked());
    if (golem == null || !golem.owner().equals(player.uuid()) || golem.isDormant() || golem.isRetired()
        || golem.entity() == null || !golem.entity().isValid() || golem.entity().isDead()) {
      return;
    }
    e.setCancelled(true);
    fire(player, golem.entity(), golem.entity().location(), false, golem);
  }

  private static boolean emptyHand(PlayerRef player) {
    ItemRef held = player.inventory().mainHand();
    return held == null || held.isEmpty() || held.type().isAir();
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    PlayerRef player = use.player();
    if (golem == null || golem.entity() == null || !golem.entity().addPassenger(player)) {
      return Outcome.MISSED;
    }
    MobRef body = golem.entity();
    long now = AdaptApi.clock().millis();
    Ride ride = new Ride(body, now + byLevel(getConfig().rideMillisByLevel, use.level()));
    rides.put(player.uuid(), ride);
    golemRiders.put(body.uuid(), player.uuid());
    StealthVeil.veil(player);
    StealthKit.shakeOffBeyond(player, 0D, SCAN_RADIUS);
    ride.fx = Fx.attach(this, body, new FxCue(RIDE_CUE, FxArgs.builder().number("height", body.height()).vector("dir", body.location().direction()).build()),
        FxKind.AESTHETIC, player);
    cue(body.location(), phase(PHASE_ENTER, body), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.SMOKE, 3, 0.3D).sound(Sounds.BLOCK_ANVIL_PLACE, 0.5F, 0.5F));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    addStat(player, "stealth.hollow-golem.rides", 1);
    return Outcome.QUIET;
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    for (Map.Entry<UUID, Ride> entry : List.copyOf(rides.entrySet())) {
      PlayerRef player = StealthKit.online(entry.getKey());
      Ride ride = entry.getValue();
      if (player == null || player.isDead() || !player.world().equals(ride.golem.world())) {
        drop(entry.getKey());
        continue;
      }
      if (!ride.golem.isValid() || ride.golem.isDead()) {
        leave(player, ride, true);
        continue;
      }
      GolemHandle handle = PairGolems.of(ride.golem);
      if (handle == null || handle.isDormant() || handle.isRetired()) {
        drop(entry.getKey());
        continue;
      }
      if (ride.leaving) {
        continue;
      }
      if (now >= ride.end || !ride.golem.passengers().contains(player)) {
        begin(player, ride);
        continue;
      }
      StealthVeil.veil(player);
    }
    veiledUntil.values().removeIf((Long until) -> until <= now);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    Ride ride = rides.get(e.player().uuid());
    if (ride != null && e.isSneaking()) {
      begin(e.player(), ride);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDismountEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Ride ride = rides.get(player.uuid());
    if (ride == null || ride.freed) {
      return;
    }
    if (e.isCancellable()) {
      e.setCancelled(true);
    }
    begin(player, ride);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef player && !e.isCancelled() && hidden(player)) {
      StealthKit.refuseTarget(e, player);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    UUID rider = golemRiders.get(e.entity().uuid());
    PlayerRef player = rider == null ? null : StealthKit.online(rider);
    if (player == null || e.isCancelled() || e.finalDamage() <= 0D) {
      return;
    }
    player.damage(e.finalDamage() * getConfig().damageShare, SHARED_DAMAGE);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    UUID rider = golemRiders.get(e.entity().uuid());
    Ride ride = rider == null ? null : rides.get(rider);
    PlayerRef player = rider == null ? null : StealthKit.online(rider);
    if (ride != null && player != null) {
      leave(player, ride, true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    drop(e.player().uuid());
  }

  /** Starts the step out: the golem creaks for half a second, then the rider leaves. */
  private void begin(PlayerRef player, Ride ride) {
    if (ride.leaving) {
      return;
    }
    ride.leaving = true;
    cue(ride.golem.location(), phase(PHASE_CREAK, ride.golem), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.sound(Sounds.BLOCK_ANVIL_STEP, 0.6F, 0.5F));
    Runnable finish = () -> leave(player, ride, false);
    if (!AdaptApi.scheduler().runEntity(player, finish, getConfig().exitCueTicks, () -> forget(player.uuid()))) {
      forget(player.uuid());
    }
  }

  /** Puts the rider out of the golem with every exit effect; {@code thrown} when the golem is destroyed. */
  private void leave(PlayerRef player, Ride ride, boolean thrown) {
    if (!rides.remove(player.uuid(), ride)) {
      return;
    }
    free(player, ride);
    if (!player.isOnline() || player.isDead()) {
      return;
    }
    Config c = getConfig();
    LivingRef victim = facing(player, ride);
    Loc from = player.location();
    Loc spot = exitSpot(player, ride, victim, from);
    ride.freed = true;
    player.teleport(spot, TeleportCause.PLUGIN);
    veiledUntil.put(player.uuid(), AdaptApi.clock().millis() + c.exitVeilTicks * TICK_MILLIS);
    StealthVeil.apply(player, c.exitVeilTicks, 0);
    if (victim != null) {
      DeathMark mark = StealthKit.enabled(DeathMark.ID, DeathMark.class);
      if (mark != null) {
        mark.open(player, victim, c.openingMillis);
      }
    }
    if (!thrown || ride.golem.isValid()) {
      taunt(player, ride.golem);
    }
    cue(spot, phase(PHASE_EXIT, ride.golem), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.LARGE_SMOKE, 3, 0.3D).sound(Sounds.ENTITY_IRON_GOLEM_STEP, 0.8F, 0.6F));
    addStat(player, "stealth.hollow-golem.exits", 1);
  }

  /** The spot behind {@code victim}, or beside the golem when none is free; the rider's own place when neither is. */
  private Loc exitSpot(PlayerRef player, Ride ride, @Nullable LivingRef victim, Loc from) {
    Config c = getConfig();
    if (victim != null && victim.isValid()) {
      Vec3 back = flat(victim.location().direction()).multiply(-c.behindBlocks);
      Loc behind = faced(victim.location().add(back.x(), 0D, back.z()), victim.location().position());
      Loc admitted = RiftBlink.admitPredicted(this, player, from, behind);
      if (admitted != null) {
        return admitted;
      }
    }
    if (ride.golem.isValid()) {
      Vec3 side = flat(ride.golem.location().direction()).multiply(-c.sideBlocks);
      Loc beside = faced(ride.golem.location().add(side.x(), 0D, side.z()), ride.golem.location().position());
      Loc admitted = RiftBlink.admitPredicted(this, player, from, beside);
      if (admitted != null) {
        return admitted;
      }
    }
    return from;
  }

  /** {@code at} turned to look at {@code toward}, level. */
  private static Loc faced(Loc at, Vec3 toward) {
    double dx = toward.x() - at.x();
    double dz = toward.z() - at.z();
    return at.withRotation((float) Math.toDegrees(Math.atan2(-dx, dz)), 0F);
  }

  private static Vec3 flat(Vec3 direction) {
    Vec3 level = new Vec3(direction.x(), 0D, direction.z());
    return level.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : level.normalize();
  }

  /** What the golem faces: its target, else the nearest creature it could be fighting ahead of it. */
  private @Nullable LivingRef facing(PlayerRef player, Ride ride) {
    MobRef golem = ride.golem;
    LivingRef aimed = golem.isValid() ? golem.target() : null;
    if (aimed != null && !aimed.isDead() && aimed.isValid() && eligible(player, aimed)) {
      return aimed;
    }
    if (!golem.isValid()) {
      return null;
    }
    Vec3 ahead = flat(golem.location().direction());
    LivingRef best = null;
    double nearest = Double.MAX_VALUE;
    for (EntityRef entity : StealthCore.nearbyEntities(golem.location(), getConfig().tauntRadius,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      LivingRef mob = (LivingRef) entity;
      Vec3 toMob = mob.location().position().subtract(golem.location().position());
      double distance = toMob.lengthSquared();
      if (mob.isDead() || !eligible(player, mob) || distance >= nearest || distance < 1.0E-6D
          || flat(toMob).dot(ahead) < getConfig().aheadDot) {
        continue;
      }
      best = mob;
      nearest = distance;
    }
    return best;
  }

  private boolean eligible(PlayerRef player, LivingRef creature) {
    return creature instanceof MobRef && !creature.uuid().equals(player.uuid()) && !TargetRules.claimed(creature)
        && TargetRules.harmable(this, player, creature);
  }

  /** Turns every creature within the taunt radius of the golem onto it for a few seconds. */
  private void taunt(PlayerRef player, MobRef golem) {
    Config c = getConfig();
    List<MobRef> pulled = new ArrayList<>();
    for (EntityRef entity : StealthCore.nearbyEntities(golem.location(), c.tauntRadius,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      MobRef mob = (MobRef) entity;
      if (pulled.size() >= c.tauntLimit) {
        break;
      }
      if (!mob.uuid().equals(golem.uuid()) && !mob.isDead() && eligible(player, mob)
          && mob.location().distanceSquared(golem.location()) <= c.tauntRadius * c.tauntRadius) {
        pulled.add(mob);
      }
    }
    for (MobRef mob : pulled) {
      AdaptApi.scheduler().runEntity(mob, () -> {
        if (!mob.commandAttack(golem, c.tauntTicks)) {
          mob.setTarget(golem);
        }
      });
    }
  }

  /** Ends a ride with no exit effects: logout, world change, stasis or a lost golem. */
  private void drop(UUID player) {
    Ride ride = rides.remove(player);
    if (ride == null) {
      return;
    }
    PlayerRef online = StealthKit.online(player);
    ride.freed = true;
    free(online, ride);
    if (online != null) {
      StealthVeil.endTimed(online, 40);
    }
  }

  private void free(@Nullable PlayerRef player, Ride ride) {
    golemRiders.remove(ride.golem.uuid());
    if (ride.fx != null) {
      ride.fx.end();
    }
    if (ride.golem.isValid()) {
      ride.freed = true;
      ride.golem.eject();
    }
  }

  private void forget(UUID player) {
    drop(player);
    veiledUntil.remove(player);
  }

  private void clearAll() {
    for (UUID player : List.copyOf(rides.keySet())) {
      drop(player);
    }
    veiledUntil.clear();
  }

  private static FxCue phase(int phase, MobRef golem) {
    return new FxCue(CUE, FxArgs.builder().integer("phase", phase).number("height", golem.height())
        .vector("dir", golem.location().direction()).build());
  }

  @Override
  public void unregister() {
    detection.cancel();
    clearAll();
    golemRiders.clear();
    super.unregister();
  }

  private static final class Ride {
    final MobRef golem;
    final long end;
    boolean leaving;
    boolean freed;
    FxAttach fx;

    Ride(MobRef golem, long end) {
      this.golem = golem;
      this.end = end;
    }
  }

  @ConfigDescription("Ride inside your own golem, hidden, then step out behind what it faces with a Death Mark opening while it pulls nearby creatures onto itself.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long you can ride inside the golem at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give a longer approach.")
    long[] rideMillisByLevel = {8_000L, 10_000L, 12_000L};
    @ConfigDoc(value = "Share of the damage the golem takes that you take too while inside.", impact = "Higher values make the ride more dangerous.")
    double damageShare = 0.5D;
    @ConfigDoc(value = "Reach in blocks round the golem whose creatures it pulls onto itself when you step out.", impact = "Higher values turn more of the fight.")
    double tauntRadius = 8D;
    @ConfigDoc(value = "How long pulled creatures keep the golem as their target, in ticks.", impact = "Higher values hold them longer.")
    int tauntTicks = 60;
    @ConfigDoc(value = "Most creatures pulled onto the golem at once.", impact = "Bounds the work per exit.")
    int tauntLimit = 32;
    @ConfigDoc(value = "Time the golem creaks before you step out, in ticks.", impact = "Higher values give watchers more warning.")
    int exitCueTicks = 10;
    @ConfigDoc(value = "How long you stay veiled after stepping out, in ticks.", impact = "Higher values give a longer opening.")
    int exitVeilTicks = 40;
    @ConfigDoc(value = "How long the Death Mark opening on the creature you step out behind stays, in milliseconds.", impact = "Higher values leave more time for the first hit.")
    long openingMillis = 2_000L;
    @ConfigDoc(value = "Blocks behind the creature you step out at.", impact = "Higher values land farther from it.")
    double behindBlocks = 1.5D;
    @ConfigDoc(value = "Blocks behind the golem you step out at when no creature is in front of it.", impact = "Higher values land farther from the golem.")
    double sideBlocks = 1.5D;
    @ConfigDoc(value = "How squarely in front of the golem a creature must stand to count as what it faces, from 0 to 1.", impact = "Higher values accept a narrower view.")
    double aheadDot = 0.3D;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 30_000L, 30_000L};
    }
  }
}
