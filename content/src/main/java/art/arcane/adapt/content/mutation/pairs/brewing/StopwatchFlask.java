package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Chronos, third ability: a harmful splash or cloud you brewed stops time for the mobs it hits. They
 * stand frozen, the shots they fired hang, and the harmful effects they carry come back to full remaining length when
 * they wake. Bosses freeze for half as long. Players are only slowed and kept from jumping, with a lockout between.
 * A freeze holds a {@link TemporalFreezeRegistry} lease until it ends; nothing is written to the creature, so a chunk
 * unload leaves nothing to undo.
 */
public final class StopwatchFlask extends PairAbility<StopwatchFlask.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final String JUMP_SLOT = "jump";
  private static final int FULL_LOCK = -6;
  private static final int STASIS_SLOWNESS = 6;
  private static final double HANG_REACH = 16D;
  private final Map<UUID, Frozen> frozen = new ConcurrentHashMap<>();
  private final Map<UUID, Long> lockouts = playerState();

  public StopwatchFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ghast_tear"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().freezeMillisByLevel, level), 1), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  public void unregister() {
    for (Frozen held : List.copyOf(frozen.values())) {
      TemporalFreezeRegistry.release(held.target(), held.lease(), null);
    }
    frozen.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    PlayerRef thrower = e.isCancelled() ? null : Brews.brewerThrew(e.potion(), e.item());
    if (thrower != null && getActiveLevel(thrower) > 0) {
      strike(thrower, BrewHits.harmfulHits(this, e), e.potion().location());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AreaEffectCloudApplyEvent e) {
    if (!e.isCancelled() && e.source() instanceof PlayerRef thrower && getActiveLevel(thrower) > 0) {
      strike(thrower, BrewHits.harmfulHits(this, e), e.cloud().location());
    }
  }

  private void strike(PlayerRef thrower, List<LivingRef> hits, Loc at) {
    List<LivingRef> fresh = new ArrayList<>();
    for (LivingRef hit : hits) {
      if (hit.isValid() && !hit.isDead() && !frozen.containsKey(hit.uuid())) {
        fresh.add(hit);
      }
    }
    if (!fresh.isEmpty()) {
      fire(thrower, null, at, false, new Strike(fresh));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Strike strike = context(Strike.class);
    if (strike == null) {
      return Outcome.MISSED;
    }
    PlayerRef thrower = use.player();
    int level = use.level();
    int stopped = 0;
    for (LivingRef target : strike.hits()) {
      boolean landed = target instanceof PlayerRef player ? slow(player, level) : freezeSoon(thrower, target, level);
      if (landed && stopped++ < ACCENT_CAP) {
        stopCue(thrower, target, false);
      }
    }
    if (stopped <= 0) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(thrower, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  boolean slow(PlayerRef target, int level) {
    long now = AdaptApi.clock().tick() * 50L;
    Long until = lockouts.get(target.uuid());
    if (until != null && until > now) {
      return false;
    }
    long millis = byLevel(getConfig().playerSlowMillisByLevel, level);
    int ticks = (int) Math.max(1L, millis / 50L);
    target.addEffect(EffectInstance.of(SLOWNESS, ticks, getConfig().playerSlowAmplifier).withAmbient(true));
    AdaptAttributeService.get().applyTimed(target, getId().toString(), JUMP_SLOT, Attributes.JUMP_STRENGTH, -1D,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    lockouts.put(target.uuid(), now + getConfig().playerLockoutMillis);
    return true;
  }

  /** Reads the brew's effects on the mob one tick on, once vanilla has applied them, then stops its time. */
  private boolean freezeSoon(PlayerRef thrower, LivingRef target, int level) {
    boolean boss = target.has(EntityTrait.BOSS) || TargetRules.isBoss(target);
    long millis = (long) (byLevel(getConfig().freezeMillisByLevel, level) * (boss ? getConfig().bossShare : 1D));
    int ticks = (int) Math.max(1L, millis / 50L);
    if (frozen.containsKey(target.uuid()) || TemporalFreezeRegistry.isFrozen(target)) {
      return false;
    }
    Frozen held = new Frozen(target, TemporalFreezeRegistry.acquire(target));
    frozen.put(target.uuid(), held);
    AdaptApi.scheduler().runEntity(target, () -> stop(thrower, held, ticks), 1L, () -> forget(held));
    return true;
  }

  private void stop(PlayerRef thrower, Frozen held, int ticks) {
    LivingRef target = held.target();
    if (!target.isValid() || target.isDead() || frozen.get(target.uuid()) != held) {
      forget(held);
      return;
    }
    BrewHits.Hit hit = BrewHits.lastHit(target, thrower.uuid());
    if (hit != null) {
      for (Id type : hit.harmfulUntil().keySet()) {
        EffectInstance effect = target.effect(type);
        if (effect != null) {
          held.carried().put(type, effect);
        }
      }
    }
    ChronosStasisField.applyStasis(this, target, STASIS_SLOWNESS, FULL_LOCK, ticks);
    target.setVelocity(Vec3.ZERO);
    hang(target, ticks);
    AdaptApi.scheduler().runEntity(target, () -> thaw(thrower, held), ticks, () -> forget(held));
  }

  private void hang(LivingRef shooter, int ticks) {
    Loc at = shooter.location();
    for (EntityRef entity : at.world().nearbyEntities(at.position(), HANG_REACH, HANG_REACH, HANG_REACH)) {
      if (entity instanceof ProjectileRef shot && shot.shooter() != null && shot.shooter().uuid().equals(shooter.uuid())
          && !shot.isInBlock()) {
        ChronosFidelity.hang(shot, ticks);
      }
    }
  }

  private void thaw(PlayerRef thrower, Frozen held) {
    LivingRef target = held.target();
    if (frozen.remove(target.uuid(), held)) {
      TemporalFreezeRegistry.release(target, held.lease(), null);
      if (target.isValid() && !target.isDead()) {
        for (EffectInstance carried : held.carried().values()) {
          EffectInstance now = target.effect(carried.type());
          if (now == null || now.durationTicks() < carried.durationTicks()) {
            target.addEffect(carried);
          }
        }
        stopCue(thrower.isOnline() ? thrower : null, target, true);
      }
    }
  }

  private void forget(Frozen held) {
    frozen.remove(held.target().uuid(), held);
    TemporalFreezeRegistry.forget(held.target().uuid());
  }

  private void stopCue(@Nullable PlayerRef cause, LivingRef target, boolean thaw) {
    Loc at = target.location();
    boolean boss = target.has(EntityTrait.BOSS);
    cue(at, new FxCue(BrewingDeclarations.Cues.STOPWATCH_FLASK, FxArgs.builder().number("height", target.height())
            .number("radius", Math.max(0.5D, target.width())).flag("thaw", thaw).flag("boss", boss).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, cause, (FxEmitter fallback) -> fallback
            .ring(Particles.REVERSE_PORTAL, 0.8D, 12, 0.1D)
            .sound(thaw ? Sounds.BLOCK_NOTE_BLOCK_HAT : Sounds.BLOCK_RESPAWN_ANCHOR_DEPLETE, thaw ? 0.5F : 0.3F, thaw ? 1.4F : 1.8F));
  }

  private record Strike(List<LivingRef> hits) {
  }

  private record Frozen(LivingRef target, TemporalFreezeRegistry.Lease lease, Map<Id, EffectInstance> carried) {
    Frozen(LivingRef target, TemporalFreezeRegistry.Lease lease) {
      this(target, lease, new HashMap<>());
    }
  }

  @ConfigDescription("Mobs hit by your harmful splash or cloud freeze in time and keep their poison for when they wake; players are slowed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long mobs freeze at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold mobs longer.")
    long[] freezeMillisByLevel = {1_000L, 1_500L, 2_000L};
    @ConfigDoc(value = "Share of the freeze a boss gets.", impact = "Higher values freeze bosses longer.")
    double bossShare = 0.5D;
    @ConfigDoc(value = "How long a player is slowed and kept from jumping at levels 1, 2 and 3, in milliseconds.", impact = "Higher values slow players longer.")
    long[] playerSlowMillisByLevel = {750L, 1_000L, 1_250L};
    @ConfigDoc(value = "Slowness level a player gets, counted from 0.", impact = "Higher values slow players harder.")
    int playerSlowAmplifier = 2;
    @ConfigDoc(value = "Time a player cannot be slowed again after a slow, in milliseconds.", impact = "Lower values let players be slowed more often.")
    long playerLockoutMillis = 15_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
