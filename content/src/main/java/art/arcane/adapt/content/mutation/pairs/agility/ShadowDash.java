package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.adaptation.stealth.StealthUnseen;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Aim an air dash at a creature to slip behind it. A blind dash while invisible shakes pursuers instead. */
public final class ShadowDash extends PairAbility<ShadowDash.Config> {
  private static final Id CUE_SMOKE = Id.adapt("agility/shadow_dash");
  private static final int SMOKE_TICKS = 40;
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);
  private final Cooldowns flank = cooldowns();
  private final Map<UUID, UUID> travelling = playerState();
  private final Map<UUID, Opening> openings = playerState();
  private final Map<UUID, Strike> strikes = playerState();
  private final Map<UUID, Deque<Long>> resets = playerState();
  private final Map<UUID, Integer> used = playerState();
  private final Map<UUID, Set<UUID>> shaken = playerState();

  public ShadowDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().backstabByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().flankMillisByLevel, level), 1), 3);
    statLore(v, Format.duration(getConfig().unseenTicks * 50L, 1), 4);
    statLore(v, Format.f(byLevel(getConfig().dashesByLevel, level)), 5);
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 6);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityPotionEffectEvent e) {
    if (e.entity() instanceof PlayerRef player && (INVISIBILITY.equals(e.modifiedType()) || AdaptIds.Effects.VEIL.equals(e.modifiedType()))
        && (e.action() == EntityPotionEffectEvent.Action.REMOVED || e.action() == EntityPotionEffectEvent.Action.CLEARED)) {
      used.remove(player.uuid());
      shaken.remove(player.uuid());
    }
  }

  // Target goals can pick up an armored player again on the very next tick.
  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityTargetEvent e) {
    if (e.target() instanceof PlayerRef player) {
      Set<UUID> hunters = shaken.get(player.uuid());
      if (hunters != null && hunters.contains(e.entity().uuid()) && hidden(player)) {
        e.setCancelled(true);
      }
    }
  }

  private boolean watchesDash(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onDash(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || travelling.containsKey(player.uuid())) {
      return;
    }
    if (flank.isReady(player.uuid(), byLevel(getConfig().flankMillisByLevel, level))) {
      Loc eye = player.eyeLocation();
      RayHit hit = player.world().rayTrace(eye.position(), eye.direction(), byLevel(getConfig().rangeByLevel, level),
          false, 0.25D, (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(player.uuid()));
      if (hit != null && hit.entity() instanceof MobRef mob && eligible(player, mob)
          && fire(player, mob, mob.location(), Mutations.farmed(player, mob))) {
        return;
      }
    }
    if (!hidden(player)) {
      used.remove(player.uuid());
      return;
    }
    if (used.getOrDefault(player.uuid(), 0) < byLevel(getConfig().dashesByLevel, getActiveLevel(player))) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (use.target() instanceof MobRef mob) {
      return cross(player, mob, use.level());
    }
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    int lost = 0;
    Set<UUID> hunters = new HashSet<>();
    for (EntityRef nearby : player.nearbyEntities(radius, radius, radius)) {
      if (nearby instanceof MobRef mob) {
        LivingRef target = mob.target();
        if (target != null && target.uuid().equals(player.uuid()) && !LoseTarget.seesThrough(mob)
            && mob.location().distance(player.location()) <= radius) {
          hunters.add(mob.uuid());
          LoseTarget.drop(mob);
          lost++;
        }
      }
    }
    if (lost == 0) {
      return Outcome.MISSED;
    }
    used.merge(player.uuid(), 1, Integer::sum);
    if (!hunters.isEmpty()) {
      UUID id = player.uuid();
      Set<UUID> lostTargets = Set.copyOf(hunters);
      shaken.put(id, lostTargets);
      AdaptApi.scheduler().runEntity(player, () -> {
        if (shaken.get(id) == lostTargets) {
          shaken.remove(id, lostTargets);
        }
      }, 10L);
    }
    StealthShadowDecoy shadows = owned(StealthShadowDecoy.ID, StealthShadowDecoy.class);
    if (shadows != null) {
      shadows.spawnDouble(this, player, player.location(), SMOKE_TICKS, 0D, mob -> false, 1);
    }
    cue(player.location(), AgilityMoves.cue(CUE_SMOKE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.SMOKE, 2, 0, 0.13D, 0, 0.1D, 0.005D));
    return Outcome.INSTANT;
  }

  private boolean eligible(PlayerRef player, MobRef mob) {
    return mob.isValid() && !mob.isDead() && !TargetRules.isBoss(mob) && !TargetRules.claimed(mob)
        && !LoseTarget.seesThrough(mob) && TargetRules.harmable(this, player, mob);
  }

  private Outcome cross(PlayerRef player, MobRef mob, int level) {
    Loc origin = player.location();
    Loc target = mob.location();
    Vec3 back = target.withRotation(target.yaw(), 0F).direction().multiply(-getConfig().behindBlocks);
    Loc destination = target.add(back).withRotation(target.yaw(), 0F);
    if (!safe(player, destination) || target.world().rayTraceBlockHit(target.position().add(0D, 0.75D, 0D),
        back.normalize(), back.length(), false) != null) {
      return Outcome.MISSED;
    }
    Loc landing = RiftBlink.admitPredicted(this, player, origin, destination);
    if (landing == null || landing.distance(destination) > 0.25D || !safe(player, landing)) {
      return Outcome.MISSED;
    }
    UUID id = player.uuid();
    travelling.put(id, mob.uuid());
    // A velocity-only blink cannot turn the player to face the target.
    RiftTeleports.phasing(player, landing);
    player.teleport(landing, TeleportCause.PLUGIN).whenComplete((Boolean moved, Throwable failure) ->
        AdaptApi.scheduler().runEntity(player, () -> {
          if (!travelling.remove(id, mob.uuid()) || !Boolean.TRUE.equals(moved) || !player.isOnline()
              || player.isDead() || getActiveLevel(player) <= 0 || !player.location().sameWorld(landing)
              || player.location().distance(landing) > 1D) {
            return;
          }
          MotionPush.velocity(player, Vec3.ZERO);
          flank.mark(id, byLevel(getConfig().flankMillisByLevel, level));
          cue(origin, AgilityMoves.cue(CUE_SMOKE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
              (FxEmitter fx) -> fx.burst(Particles.SMOKE, 3, 0.12D).sound(Sounds.BLOCK_WOOL_STEP, 0.6F, 1.2F));
          if (target.sameWorld(mob.location()) && eligible(player, mob)) {
            int ticks = getConfig().unseenTicks;
            openings.put(id, new Opening(mob.uuid(), AgilityMoves.now() + ticks));
            StealthUnseen.mark(mob, player, ticks);
          }
        }));
    return Outcome.QUIET;
  }

  private static boolean safe(PlayerRef player, Loc spot) {
    return RiftBlinkPath.isSafeDestination(spot, player.height()) && spot.world().blockAt(spot.add(0D, -0.1D, 0D)).isSolid();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || e.damage() <= 0D || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof MobRef mob)) {
      return;
    }
    Opening opening = openings.get(player.uuid());
    if (opening == null || !opening.mob.equals(mob.uuid()) || AgilityMoves.now() >= opening.until
        || !StealthUnseen.marked(mob, player) || !eligible(player, mob)) {
      return;
    }
    int level = getActiveDamageLevel(player, mob);
    if (level > 0 && openings.remove(player.uuid(), opening)) {
      e.setDamage(e.damage() * (1D + byLevel(getConfig().backstabByLevel, level)));
      strikes.put(player.uuid(), new Strike(opening, e.dispatchId()));
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void settled(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player)) {
      return;
    }
    UUID id = player.uuid();
    Strike strike = strikes.get(id);
    if (strike == null || strike.dispatch != e.dispatchId()) {
      return;
    }
    if (e.isCancelled() || e.finalDamage() <= 0D) {
      strikes.remove(id, strike);
      openings.putIfAbsent(id, strike.opening);
    } else {
      AdaptApi.scheduler().runEntity(player, () -> strikes.remove(id, strike), 1L);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef player = e.killer();
    if (player == null || e.platformCancelled() || e.cause() != DamageCause.ENTITY_ATTACK
        || e.directDamager() == null || !player.uuid().equals(e.directDamager().uuid())) {
      return;
    }
    UUID id = player.uuid();
    Strike strike = strikes.get(id);
    if (strike == null || !strike.opening.mob.equals(e.entity().uuid()) || !strikes.remove(id, strike)
        || getActiveLevel(player) <= 0 || Mutations.farmed(player, e.entity())) {
      return;
    }
    Deque<Long> chain = resets.computeIfAbsent(id, (UUID key) -> new ArrayDeque<>());
    long now = AgilityMoves.now();
    while (!chain.isEmpty() && now - chain.peekFirst() >= 200L) {
      chain.removeFirst();
    }
    if (chain.size() < getConfig().chainResetsPer10s) {
      chain.addLast(now);
      flank.clear(id);
      AgilityMoves.refundAirCharges(player, 1);
    }
  }

  private record Opening(UUID mob, long until) {
  }

  private record Strike(Opening opening, long dispatch) {
  }

  private static boolean hidden(PlayerRef player) {
    return player.isInvisible() || StealthFx.veiled(player);
  }

  @ConfigDescription("Air dash behind an aimed creature for one backstab. A kill can reset the dash.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Maximum target range for a dash in blocks.", impact = "Higher values reach more distant creatures.")
    double[] rangeByLevel = {12D, 14D, 16D};
    @ConfigDoc(value = "Fraction of extra melee damage from behind.", impact = "Higher values make a killing strike more likely.")
    double[] backstabByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Time between aimed dashes in milliseconds.", impact = "Higher values space dashes farther apart.")
    long[] flankMillisByLevel = {10_000L, 8_000L, 6_000L};
    @ConfigDoc(value = "Distance behind the target to land in blocks.", impact = "Higher values leave a longer reach for the strike.")
    double behindBlocks = 1.5D;
    @ConfigDoc(value = "Backstab window in ticks.", impact = "Higher values give more time to line up the hit.")
    int unseenTicks = 30;
    @ConfigDoc(value = "Maximum kill resets in any ten seconds.", impact = "Higher values allow longer chains through a group.")
    int chainResetsPer10s = 2;
    @ConfigDoc(value = "Hidden dashes per stretch of invisibility at levels 1, 2 and 3.", impact = "Higher values shake hunters off more often.")
    int[] dashesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Radius in which hunters lose you at levels 1, 2 and 3, in blocks.", impact = "Higher values shake off more hunters.")
    double[] radiusByLevel = {6D, 8D, 10D};
  }
}
