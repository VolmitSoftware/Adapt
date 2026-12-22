package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Agility, third ability: stopping a Slipstream run holds its speed for a few seconds instead of
 * throwing it away, and mobs passed at speed are caught in your wake: slowed once, then stopped in time by your first
 * hit, which lands harder the faster you were.
 */
public final class SlowWake extends PairAbility<SlowWake.Config> {
  static final Id CUE = Id.adapt("chronos/slow_wake");
  static final Id MARK_CUE = Id.adapt("chronos/slow_wake_mark");
  static final Id HELD_CUE = Id.adapt("chronos/escape_hour_trail");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  private final Map<UUID, Map<UUID, Mark>> marks = new ConcurrentHashMap<>();
  private final Map<UUID, Long> lastScan = new ConcurrentHashMap<>();
  private final Map<UUID, FxAttach> held = new ConcurrentHashMap<>();
  private Subscription resets = Subscription.NONE;

  public SlowWake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    requires(Slipstream.ID);
  }

  /** A mob caught in one runner's wake: until when, and the ripple at its feet. */
  private record Mark(LivingRef mob, long until, FxAttach ripple) {
  }

  /** The sprint stop that starts a hold. */
  private record Hold(PlayerToggleSprintEvent stop) {
  }

  @Override
  protected void onRuntimeActivated() {
    resets = Slipstream.onReset((PlayerRef player, Double bonus) -> endHeld(player.uuid()));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().hitBonusCapByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerToggleSprintEvent e) {
    PlayerRef player = e.player();
    if (e.isSprinting()) {
      if (!held.isEmpty()) {
        endHeld(player.uuid());
      }
      return;
    }
    Slipstream stream = slipstream();
    if (stream == null || getActiveLevel(player) <= 0 || stream.bonus(player) < getConfig().holdMinimumBonus) {
      return;
    }
    fire(player, null, player.location(), false, new Hold(e));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSprinting()) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Long scanned = lastScan.get(player.uuid());
    if (scanned != null && now - scanned < getConfig().scanMillis) {
      return;
    }
    Slipstream stream = slipstream();
    int level = getActiveLevel(player);
    if (stream == null || level <= 0 || stream.bonus(player) < getConfig().wakeMinimumBonus) {
      return;
    }
    lastScan.put(player.uuid(), now);
    wake(player, level, now);
  }

  /** Marks and slows the enemies the runner passes, never more than the cap at once. */
  private void wake(PlayerRef player, int level, long now) {
    Map<UUID, Mark> mine = marks.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    mine.values().removeIf((Mark mark) -> {
      boolean over = mark.until() <= now || mark.mob().isDead() || !mark.mob().isValid();
      if (over) {
        mark.ripple().end();
      }
      return over;
    });
    double radius = byLevel(getConfig().radiusByLevel, level);
    Loc at = player.location();
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (mine.size() >= getConfig().maxMarked) {
        return;
      }
      if (!(entity instanceof LivingRef mob) || mine.containsKey(mob.uuid()) || !markable(player, mob)) {
        continue;
      }
      FxAttach ripple = Fx.attach(this, mob, new FxCue(MARK_CUE, FxArgs.builder().entity("owner", player.uuid()).build()),
          FxKind.AESTHETIC, player);
      mine.put(mob.uuid(), new Mark(mob, now + getConfig().markMillis, ripple));
      mob.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
      long markTicks = Math.max(1L, getConfig().markMillis / 50L);
      if (!AdaptApi.scheduler().runEntity(mob, ripple::end, markTicks, ripple::end)) {
        ripple.end();
      }
    }
  }

  /** A hostile mob the runner may harm: never a player, pet, villager, golem or anything claimed or protected. */
  private boolean markable(PlayerRef player, LivingRef mob) {
    return !(mob instanceof PlayerRef) && mob.has(EntityTrait.ENEMY) && !mob.isDead() && !TargetRules.claimed(mob)
        && TargetRules.harmable(this, player, mob);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (marks.isEmpty() || e.isCancelled() || AbilityDamage.dealing() || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    PlayerRef player = attacker(e.damager());
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    Map<UUID, Mark> mine = marks.get(player.uuid());
    Mark mark = mine == null ? null : mine.get(target.uuid());
    if (mark == null || mark.until() <= AdaptApi.clock().millis() || !TargetRules.harmable(this, player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  private static @Nullable PlayerRef attacker(EntityRef damager) {
    if (damager instanceof PlayerRef player) {
      return player;
    }
    return damager instanceof ProjectileRef projectile && projectile.shooter() instanceof PlayerRef shooter ? shooter : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Hold hold = context(Hold.class);
    if (hold != null) {
      return hold(player, use.level());
    }
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    Map<UUID, Mark> mine = marks.get(player.uuid());
    Mark mark = mine == null ? null : mine.remove(target.uuid());
    if (mark == null) {
      return Outcome.MISSED;
    }
    mark.ripple().end();
    Slipstream stream = slipstream();
    double bonus = Math.min(stream == null ? 0D : stream.bonus(player) / 2D,
        byLevel(getConfig().hitBonusCapByLevel, use.level()));
    if (bonus > 0D) {
      e.setDamage(e.damage() * (1D + bonus));
    }
    if (TargetRules.isBoss(target)) {
      if (!ChronosTime.slow(target, getConfig().freezeTicks, getConfig().bossSlowAmplifier)) {
        target.addEffect(EffectInstance.of(SLOWNESS, getConfig().freezeTicks, getConfig().bossSlowAmplifier));
      }
    } else {
      ChronosRoot.root(target, getConfig().freezeTicks, getConfig().freezeAmplifier);
    }
    struck(player, target, bonus);
    return Outcome.QUIET;
  }

  /** Holds the Slipstream speed through the stop and shows the held time on the hotbar clock. */
  private Outcome hold(PlayerRef player, int level) {
    Slipstream stream = slipstream();
    if (stream == null) {
      return Outcome.MISSED;
    }
    long millis = byLevel(getConfig().holdMillisByLevel, level);
    stream.hold(player, millis);
    long now = AdaptApi.clock().millis();
    HudStatus.duration(player.uuid(), this, now, millis);
    endHeld(player.uuid());
    FxAttach trail = Fx.attach(this, player, FxCue.of(HELD_CUE), FxKind.AESTHETIC, player);
    held.put(player.uuid(), trail);
    long ticks = Math.max(1L, millis / 50L);
    if (!AdaptApi.scheduler().runEntity(player, () -> {
      if (held.remove(player.uuid(), trail)) {
        trail.end();
      }
    }, ticks, trail::end)) {
      endHeld(player.uuid());
    }
    return Outcome.QUIET;
  }

  /** The freeze hit: a cracked-glass ring of amethyst round the struck point and a puff of the runner's air. */
  private void struck(PlayerRef player, LivingRef target, double bonus) {
    Loc contact = FxAnchors.contact(target, player.location());
    Vec3 toward = contact.position().subtract(player.location().position()).withY(0D);
    Vec3 push = toward.lengthSquared() > 1.0E-6D ? toward.normalize() : Vec3.ZERO;
    double height = target.height();
    cue(contact, new FxCue(CUE, FxArgs.builder().vector("direction", push).number("height", height)
        .number("bonus", bonus).integer("ticks", getConfig().freezeTicks).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.dust(SkillMaterial.CHRONOS_AMETHYST, 0.8F), 8, 0D, 0D, 0D, 0.35D, 0D)
        .particle(Particles.CLOUD, 3, push.x() * 0.3D, 0D, push.z() * 0.3D, 0.1D, 0.02D)
        .particle(ChronosCues.fallingSand(), 3, 0D, -0.2D * height, 0D, 0.15D, 0D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_BREAK, 0.7F, 1.6F));
    ChronosCues.packCard(this, contact, player, PackLook.CRACK, SkillMaterial.CHRONOS_AMETHYST, 0.9D, Quat.IDENTITY, 8);
  }

  private void endHeld(UUID player) {
    FxAttach trail = held.remove(player);
    if (trail != null) {
      trail.end();
    }
  }

  private void forget(UUID player) {
    endHeld(player);
    lastScan.remove(player);
    Map<UUID, Mark> mine = marks.remove(player);
    if (mine != null) {
      for (Mark mark : mine.values()) {
        mark.ripple().end();
      }
    }
  }

  private static @Nullable Slipstream slipstream() {
    Slipstream stream = owned(Slipstream.ID, Slipstream.class);
    return stream == null || !stream.isEnabled() ? null : stream;
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    forget(e.player().uuid());
  }

  @Handle
  public void on(PlayerDeathEvent e) {
    forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    forget(e.player().uuid());
  }

  @Override
  public void unregister() {
    resets.cancel();
    for (UUID player : List.copyOf(marks.keySet())) {
      forget(player);
    }
    for (UUID player : List.copyOf(held.keySet())) {
      endHeld(player);
    }
    super.unregister();
  }

  @ConfigDescription("Stopping a Slipstream run holds its speed, and mobs you run past are slowed, then stopped by your first hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long Slipstream's speed is held after you stop sprinting, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the speed through longer fights.")
    long[] holdMillisByLevel = {4000L, 6000L, 8000L};
    @ConfigDoc(value = "Smallest Slipstream bonus, as a share of walking speed, that a stop holds.", impact = "Higher values need a longer run before the speed is held.")
    double holdMinimumBonus = 0.2D;
    @ConfigDoc(value = "Smallest Slipstream bonus, as a share of walking speed, at which passed mobs are marked.", impact = "Higher values need a faster run to catch mobs in the wake.")
    double wakeMinimumBonus = 0.4D;
    @ConfigDoc(value = "Blocks around you that the wake reaches at levels 1, 2 and 3.", impact = "Higher values catch more of a pack.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How often the wake looks for mobs while you sprint, in milliseconds.", impact = "Lower values catch mobs sooner at a small cost.")
    long scanMillis = 500L;
    @ConfigDoc(value = "How long a mob stays marked, in milliseconds; it can be slowed again only after.", impact = "Higher values leave more time to turn and hit.")
    long markMillis = 6000L;
    @ConfigDoc(value = "Most mobs marked at once.", impact = "Higher values catch bigger packs.")
    int maxMarked = 12;
    @ConfigDoc(value = "Ticks of Slowness a mob gets when it is marked.", impact = "Higher values keep marked mobs slow longer.")
    int slowTicks = 30;
    @ConfigDoc(value = "Slowness amplifier a marked mob gets; 1 is Slowness II.", impact = "Higher values slow marked mobs more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Most extra damage of the first hit on a marked mob at levels 1, 2 and 3, as a share; the hit adds half your held Slipstream bonus up to this.", impact = "Higher values let fast runs hit harder.")
    double[] hitBonusCapByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Ticks a marked mob stays stopped after your first hit.", impact = "Higher values leave the mob open longer.")
    int freezeTicks = 20;
    @ConfigDoc(value = "Slowness amplifier of the stop where entity ticks cannot be stopped.", impact = "Higher values hold the mob more still.")
    int freezeAmplifier = 6;
    @ConfigDoc(value = "Slowness amplifier a boss gets instead of being stopped.", impact = "Higher values slow bosses more.")
    int bossSlowAmplifier = 3;
  }
}
