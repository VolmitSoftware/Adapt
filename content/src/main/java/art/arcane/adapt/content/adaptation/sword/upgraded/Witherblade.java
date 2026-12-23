package art.arcane.adapt.content.adaptation.sword.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.LingeringSound;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.sword.SwordBleed;
import art.arcane.adapt.content.adaptation.sword.SwordPreferences;
import art.arcane.adapt.content.adaptation.sword.SwordStrikes;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/** Poisoned Blade and Bloody Blade fused: sword hits wither and bleed the target, which cannot heal meanwhile. */
public class Witherblade extends SkillUpgrade<Witherblade.Config> {
  public static final Id ID = Id.adapt("swords/upgrade/witherblade");

  private static final Id WITHER = Id.minecraft("wither");
  private static final Rgb ASH = Rgb.of(0x2B2B2B);
  private static final double PACK_REACH = 48D;
  private static final int PACK_TICKS = 6;
  private static final double FLAKE_REACH = 32D;
  private static final int FLAKE_TICKS = 20;
  private final Cooldowns cooldowns = cooldowns();
  private final Map<UUID, FxAttach> edges = new ConcurrentHashMap<>();
  private final Map<UUID, Long> noRegenUntil = new ConcurrentHashMap<>();
  private final Map<UUID, List<Wound>> wounds = new ConcurrentHashMap<>();
  private static final List<BleedListener> BLEED_LISTENERS = new CopyOnWriteArrayList<>();

  public Witherblade() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("wither_rose"));
    declareOvercharge();
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, SwordPreferences.TARGETS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getDurationMillis(level), 1), 1);
    statLore(v, Format.f(getBleedDamage(level), 2), 2);
    statLore(v, TextFormat.RED, "* ", Format.duration(getCooldownMillis(level), 1), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e);
    if (combat != null && SwordStrikes.countsAsSword(combat.attacker(), combat.weapon())) {
      strike(combat.attacker(), combat.target(), combat.level(), true);
    }
  }

  /**
   * Witherblade's wither, bleed and no-heal on {@code target} as the player's own sword hit would lay them, at their
   * level (level 1 without the upgrade), under Witherblade's cooldown and target preference. False when refused.
   */
  public boolean apply(PlayerRef player, LivingRef target) {
    return canDamageTarget(player, target) && strike(player, target, Math.max(1, getActiveLevel(player)), true);
  }

  /** Witherblade's bleed alone at the attacker's level, with no cooldown; the target cannot heal while it runs. */
  public boolean applyBleed(PlayerRef attacker, LivingRef target) {
    if (!canDamageTarget(attacker, target)) {
      return false;
    }
    int level = Math.max(1, getActiveLevel(attacker));
    long durationMillis = getDurationMillis(level);
    if (!startBleed(attacker, target, getBleedDamage(level), durationMillis, false)) {
      return false;
    }
    stopHealing(target, durationMillis);
    return true;
  }

  /**
   * Starts a Witherblade bleed at the owner's level for {@code millis}; {@code noJump} travels with it to the
   * {@link #onBleed} listeners, so a bleed copied from a dying creature is not copied again.
   */
  public boolean bleed(PlayerRef owner, LivingRef target, long millis, boolean noJump) {
    return millis > 0L && canDamageTarget(owner, target)
        && startBleed(owner, target, getBleedDamage(Math.max(1, getActiveLevel(owner))), millis, noJump);
  }

  /** Whether {@code target} still bleeds from a Witherblade bleed {@code owner} started. */
  public boolean bleedingFrom(LivingRef target, PlayerRef owner) {
    long now = System.currentTimeMillis();
    for (Wound wound : wounds.getOrDefault(target.uuid(), List.of())) {
      if (wound.owner().equals(owner.uuid()) && wound.live(now)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Ends every Witherblade bleed on {@code target} before its next pulse and returns the damage the pulses not yet
   * dealt would have done; 0 when it does not bleed. The wound's no-heal time is left to run out.
   */
  public double detonateBleed(LivingRef target) {
    List<Wound> ended = wounds.remove(target.uuid());
    if (ended == null) {
      return 0D;
    }
    long now = System.currentTimeMillis();
    double left = 0D;
    for (Wound wound : ended) {
      if (wound.live(now)) {
        left += wound.damageLeft(now);
      }
      wound.cancelled().set(true);
    }
    return left;
  }

  /**
   * Witherblade's full on-hit on {@code target} for a hit that was not a sword swing: wither, bleed and no-heal at the
   * attacker's level (level 1 without the upgrade), with no cooldown asked or spent.
   */
  public void applyStacks(PlayerRef attacker, LivingRef target) {
    if (canDamageTarget(attacker, target)) {
      strike(attacker, target, Math.max(1, getActiveLevel(attacker)), false);
    }
  }

  /** Witherblade's on-hit for an ability strike, under its cooldown and target preference, as {@link #apply} does. */
  public void applyHit(PlayerRef attacker, LivingRef target) {
    apply(attacker, target);
  }

  /**
   * Reports each Witherblade bleed pulse that dealt damage, on the attacker's thread, and the death of a creature
   * still bleeding, on its own thread.
   */
  public static Subscription onBleed(BleedListener listener) {
    BLEED_LISTENERS.add(listener);
    return () -> BLEED_LISTENERS.remove(listener);
  }

  public interface BleedListener {
    void bled(PlayerRef attacker, LivingRef target, long remainingMillis, boolean noJump, boolean died);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef target = e.entity();
    List<Wound> ended = wounds.remove(target.uuid());
    long now = System.currentTimeMillis();
    if (ended == null || BLEED_LISTENERS.isEmpty()) {
      return;
    }
    Wound longest = null;
    for (Wound wound : ended) {
      if (wound.live(now) && (longest == null || wound.until() > longest.until())) {
        longest = wound;
      }
    }
    PlayerRef owner = longest == null ? null : AdaptApi.platform().host().player(longest.owner());
    if (owner != null) {
      report(owner, target, longest, now, true);
    }
  }

  private boolean strike(PlayerRef player, LivingRef target, int level, boolean cooldown) {
    if (!preference(player, SwordPreferences.TARGETS).accepts(target)) {
      return false;
    }
    long cooldownMillis = getCooldownMillis(level);
    if (cooldown && !cooldowns.isReady(player.uuid(), cooldownMillis)) {
      return false;
    }

    long durationMillis = getDurationMillis(level);
    if (!startBleed(player, target, getBleedDamage(level), durationMillis, false)) {
      return false;
    }
    if (cooldown) {
      cooldowns.mark(player.uuid(), cooldownMillis);
    }
    durationMillis = Math.round(durationMillis * overcharge(player));
    int durationTicks = (int) Math.max(1L, durationMillis / 50L);
    target.addEffect(EffectInstance.of(WITHER, durationTicks, level >= getMaxLevel() ? getConfig().witherAmplifierAtMaxLevel : 0));
    stopHealing(target, durationMillis);

    cue(player, MutationCue.FIGHT);
    LingeringSound lingering = linger(target);
    AdaptApi.scheduler().runEntity(target, lingering::stop, durationTicks);
    Loc contact = FxAnchors.contact(target, player.location());
    cue(contact, new FxCue(SwordsDeclarations.CUE_WITHERBLADE, FxArgs.builder().vector("direction", player.location().direction()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.dustBurst(ASH, 10, 0.3D, 1.1F));
    wither(player, target, durationTicks);
    return true;
  }

  private boolean startBleed(PlayerRef owner, LivingRef target, double damagePerPulse, long millis, boolean noJump) {
    long now = System.currentTimeMillis();
    Wound wound = new Wound(owner.uuid(), now, now + millis, noJump, damagePerPulse, new AtomicBoolean());
    SwordBleed pulses = new SwordBleed(this, (PlayerRef source, double dealt) -> {
      addStat(source, "swords.witherblade.bleed-damage", dealt);
      report(source, target, wound, System.currentTimeMillis(), false);
    }, () -> !wound.cancelled().get());
    if (!pulses.start(target, owner, damagePerPulse, SwordBleed.procCount(millis))) {
      return false;
    }
    wounds.values().removeIf((List<Wound> held) -> {
      held.removeIf((Wound old) -> !old.live(now));
      return held.isEmpty();
    });
    wounds.computeIfAbsent(target.uuid(), (UUID id) -> new CopyOnWriteArrayList<>()).add(wound);
    return true;
  }

  private static void report(PlayerRef owner, LivingRef target, Wound wound, long now, boolean died) {
    long remaining = Math.max(0L, wound.until() - now);
    for (BleedListener listener : BLEED_LISTENERS) {
      listener.bled(owner, target, remaining, wound.noJump(), died);
    }
  }

  private record Wound(UUID owner, long started, long until, boolean noJump, double damagePerPulse,
                       AtomicBoolean cancelled) {
    boolean live(long now) {
      return until > now && !cancelled.get();
    }

    double damageLeft(long now) {
      long left = Math.max(0L, until - Math.max(now, started));
      return damagePerPulse * SwordBleed.procCount(left);
    }
  }

  /**
   * The wound and the edge for the wither's length: the withered cut on the target in its own body frame, the ash band
   * on the wielder's blade (a fresh hit restarts it), and for viewers the cut is not sent to ash flakes shed once a second.
   */
  private void wither(PlayerRef player, LivingRef target, int durationTicks) {
    Loc feet = target.location();
    Loc from = player.location();
    double toward = Math.toDegrees(Math.atan2(-(from.x() - feet.x()), from.z() - feet.z()));
    double chest = target.height() * 0.6D;
    FxArgs wound = FxArgs.builder()
        .integer("ticks", durationTicks)
        .number("angle", toward - feet.yaw())
        .number("chest", chest)
        .number("skin", target.width() * 0.5D + 0.02D)
        .build();
    FxAttach cut = Fx.attach(this, target, new FxCue(SwordsDeclarations.CUE_WITHERBLADE_WOUND, wound), FxKind.AESTHETIC, player);
    if (cut.active()) {
      AdaptApi.scheduler().runEntity(target, cut::end, durationTicks);
    }
    FxAttach previous = edges.remove(player.uuid());
    if (previous != null) {
      previous.end();
    }
    FxAttach edge = Fx.attach(this, player, new FxCue(SwordsDeclarations.CUE_WITHERBLADE_EDGE,
        FxArgs.builder().integer("ticks", durationTicks).build()), FxKind.AESTHETIC, player);
    if (edge.active()) {
      edges.put(player.uuid(), edge);
      AdaptApi.scheduler().runEntity(player, () -> {
        edge.end();
        edges.remove(player.uuid(), edge);
      }, durationTicks);
    }
    Loc at = feet.add(0D, chest, 0D);
    Predicate<PlayerRef> audience = GearRigs.audience(cut.active());
    if (PackScene.viewerNear(at, PACK_REACH, audience)) {
      PackScene scene = PackScene.open(this, at, PACK_REACH, PACK_TICKS + 12, FxKind.AESTHETIC, player, 1D, audience);
      if (scene != null) {
        scene.part(PackLook.VEIL_SMALL, ASH, Vec3.ZERO, new Vec3(0.25D, 0.25D, 0.25D), Quat.IDENTITY, 0D);
        scene.show();
        scene.later(PACK_TICKS, () -> scene.end(4, 1D));
      }
    }
    flakes(player, target, chest, durationTicks, audience);
  }

  /** Three ash flakes at the target's chest each second, sent only to {@code audience}. */
  private void flakes(PlayerRef cause, LivingRef target, double chest, int ticksLeft, Predicate<PlayerRef> audience) {
    if (ticksLeft <= 0 || !target.isValid() || target.isDead()) {
      return;
    }
    Loc at = target.location().add(0D, chest, 0D);
    for (PlayerRef viewer : target.world().players()) {
      if (viewer.location().sameWorld(at) && viewer.location().distanceSquared(at) <= FLAKE_REACH * FLAKE_REACH
          && audience.test(viewer)) {
        Fx.now(this, at, FxPriority.AMBIENT, FxKind.AESTHETIC, cause).only(viewer)
            .particle(Particles.ASH, 3, 0D, 0D, 0D, 0.15D, 0D);
      }
    }
    AdaptApi.scheduler().runEntity(target, () -> flakes(cause, target, chest, ticksLeft - FLAKE_TICKS, audience), FLAKE_TICKS);
  }

  /** {@code target} cannot heal for {@code durationMillis}; a longer wound already running is kept. */
  public void stopHealing(LivingRef target, long durationMillis) {
    if (durationMillis <= 0L) {
      return;
    }
    long now = System.currentTimeMillis();
    noRegenUntil.values().removeIf((Long until) -> until < now);
    noRegenUntil.merge(target.uuid(), now + durationMillis, Math::max);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityRegainHealthEvent e) {
    Long until = noRegenUntil.get(e.entity().uuid());
    if (until == null) {
      return;
    }
    if (until < System.currentTimeMillis()) {
      noRegenUntil.remove(e.entity().uuid(), until);
      return;
    }
    e.setCancelled(true);
  }

  public long getDurationMillis(int level) {
    return (long) (getConfig().durationMillisBase + (level * getConfig().durationMillisPerLevel));
  }

  public double getBleedDamage(int level) {
    return Math.max(0.01D, getConfig().bleedDamageBase + ((level - 1) * getConfig().bleedDamagePerLevel));
  }

  long getCooldownMillis(int level) {
    return (long) Math.max(getConfig().minimumCooldownMillis,
        getConfig().cooldownMillisBase - (level * getConfig().cooldownMillisPerLevel));
  }

  @ConfigDescription("Sword hits wither and bleed the target; it cannot heal while the wither lasts.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Wither and bleed duration before level scaling, in milliseconds.", impact = "Higher values make every hit last longer.")
    double durationMillisBase = 2000;
    @ConfigDoc(value = "Wither and bleed duration added per level, in milliseconds.", impact = "Higher values widen the gap between levels.")
    double durationMillisPerLevel = 1000;
    @ConfigDoc(value = "Bleed damage per pulse at level 1.", impact = "Higher values make the bleed hit harder.")
    double bleedDamageBase = 0.5;
    @ConfigDoc(value = "Bleed damage per pulse added for each level after the first.", impact = "Higher values reward higher levels more.")
    double bleedDamagePerLevel = 0.25;
    @ConfigDoc(value = "Wither amplifier at the maximum level; lower levels use amplifier 0.", impact = "Higher values make the wither tick faster at the top level.")
    int witherAmplifierAtMaxLevel = 1;
    @ConfigDoc(value = "Cooldown before level scaling, in milliseconds.", impact = "Higher values make the effect rarer.")
    double cooldownMillisBase = 4500;
    @ConfigDoc(value = "Cooldown removed per level, in milliseconds.", impact = "Higher values make higher levels fire more often.")
    double cooldownMillisPerLevel = 1000;
    @ConfigDoc(value = "Shortest cooldown at any level, in milliseconds.", impact = "Lower values allow more frequent withering.")
    double minimumCooldownMillis = 1500;
  }
}
