package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Agility, third ability: when a shot misses you through your dodge or your recovery jump throws you
 * out of a hit, your nearest following or guarding golem charges whoever tried, and its next hit on them lands harder
 * and knocks them away from you. On a mutated Agility line Untouchable holds Cat Reflexes and Kip-Up, so its sidestep
 * and its recovery jump are the triggers.
 */
public final class FeintReply extends PairAbility<FeintReply.Config> {
  private static final Id SPEED = Id.minecraft("speed");

  private final Golems.Cooldowns golems = new Golems.Cooldowns();
  private final Map<UUID, Reply> replies = new ConcurrentHashMap<>();
  private final Map<UUID, Struck> primed = new ConcurrentHashMap<>();
  private Subscription sidestepHook = Subscription.NONE;

  public FeintReply(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("target"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().golemCooldownMillis, 0), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    sidestepHook = Untouchable.onSidestep((PlayerRef player, ProjectileRef projectile) ->
        reply(player, projectile.shooter() instanceof LivingRef shooter ? shooter : null));
  }

  @Override
  public void unregister() {
    sidestepHook.cancel();
    golems.clear();
    replies.clear();
    primed.clear();
    super.unregister();
  }

  /** A hit that primes Untouchable's recovery jump: remembers who struck, until the recovery window closes. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void struck(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || getActiveLevel(player) <= 0) {
      return;
    }
    Untouchable guard = untouchable(player);
    LivingRef attacker = e.damager() instanceof ProjectileRef shot ? (shot.shooter() instanceof LivingRef shooter ? shooter : null)
        : e.damager() instanceof LivingRef living ? living : null;
    if (guard == null || attacker == null || attacker.uuid().equals(player.uuid())) {
      return;
    }
    long window = guard.getRecoveryWindowMillis(guard.getActiveLevel(player));
    primed.put(player.uuid(), new Struck(attacker, System.currentTimeMillis() + window, window));
  }

  /**
   * Untouchable clears its struck mark when the recovery jump throws the player, on the server and the kernel path
   * alike, so a mark gone before the window closed is a Kip-Up.
   */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Struck hit = primed.get(player.uuid());
    if (hit == null) {
      return;
    }
    Untouchable guard = untouchable(player);
    if (guard == null || System.currentTimeMillis() > hit.until()) {
      primed.remove(player.uuid(), hit);
      return;
    }
    if (guard.struckAt.remaining(player.uuid(), hit.window() * 2L) > 0L) {
      return;
    }
    primed.remove(player.uuid(), hit);
    reply(player, hit.attacker());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    primed.remove(e.player().uuid());
  }

  private static @Nullable Untouchable untouchable(PlayerRef player) {
    Untouchable guard = PairAbility.owned(Untouchable.ID, Untouchable.class);
    return guard != null && guard.getActiveLevel(player) > 0 ? guard : null;
  }

  /** An evasion saved the player from {@code attacker}: the nearest ready golem on duty answers it. */
  void reply(PlayerRef player, @Nullable LivingRef attacker) {
    if (attacker == null || attacker.isDead() || getActiveLevel(player) <= 0 || TargetRules.isAlly(player, attacker)
        || Golems.of(attacker).isPresent() || !canDamageTarget(player, attacker)) {
      return;
    }
    long now = System.currentTimeMillis();
    GolemHandle golem = OwnedGolems.nearest(player, player.location(), byLevel(getConfig().radiusByLevel, getActiveLevel(player)),
        (GolemHandle h) -> onDuty(h) && golems.ready(h.id(), now));
    if (golem != null) {
      fire(player, attacker, golem.entity().location(), false, golem);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    PlayerRef player = use.player();
    if (golem == null || !(use.target() instanceof LivingRef attacker)) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    golems.start(golem.id(), now, getConfig().golemCooldownMillis);
    MobRef body = golem.entity();
    replies.put(body.uuid(), new Reply(attacker.uuid(), player.uuid(), use.level(), now + getConfig().windowMillis));
    AdaptApi.scheduler().runEntity(body, () -> {
      GolemancyRuntime.brain(body).ifPresent((GolemBrain brain) -> brain.command(attacker, now + getConfig().windowMillis));
      body.setTarget(attacker);
      body.addEffect(EffectInstance.of(SPEED, getConfig().speedTicks, getConfig().speedAmplifier));
    });
    Vec3 eyes = body.location().position().add(0D, body.height() * 0.85D, 0D);
    Vec3 offset = eyes.subtract(player.location().position());
    cue(player.location(), new FxCue(GolemancyDeclarations.CUE_FEINT_REPLY, FxArgs.builder()
            .vector("golem", eyes).flag("punch", false).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.END_ROD, 2, offset.x(), offset.y(), offset.z(), 0.15D, 0D)
            .sound(Sounds.ENTITY_IRON_GOLEM_STEP, 0.6F, 1.2F));
    return Outcome.QUIET;
  }

  /** A golem's first hit on its answered attacker within the window lands harder and knocks it away from the owner. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof MobRef body) || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    Reply reply = replies.get(body.uuid());
    if (reply == null || !reply.target().equals(victim.uuid())) {
      return;
    }
    replies.remove(body.uuid());
    if (System.currentTimeMillis() > reply.until() || victim instanceof PlayerRef) {
      return;
    }
    e.setDamage(e.damage() * (1D + byLevel(getConfig().bonusByLevel, reply.level())));
    PlayerRef owner = AdaptApi.platform().host().player(reply.owner());
    Vec3 from = owner != null && owner.location().sameWorld(victim.location()) ? owner.location().position() : body.location().position();
    Vec3 away = victim.location().position().subtract(from).withY(0D);
    if (away.lengthSquared() < 1.0E-6D) {
      away = victim.location().position().subtract(body.location().position()).withY(0D);
    }
    Vec3 push = away.lengthSquared() < 1.0E-6D ? Vec3.ZERO
        : away.normalize().multiply(getConfig().knockbackBlocks * getConfig().knockbackSpeedPerBlock).withY(getConfig().knockbackLift);
    AdaptApi.scheduler().runEntity(victim, () -> victim.setVelocity(push), 1L);
    cue(victim.location(), new FxCue(GolemancyDeclarations.CUE_FEINT_REPLY, FxArgs.builder()
            .vector("golem", body.location().position().add(0D, body.height() * 0.6D, 0D)).flag("punch", true).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx.particle(Particles.CRIT, 6, 0D, victim.height() * 0.6D, 0D, 0.25D, 0.1D)
            .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.9F, 1.1F));
  }

  private static boolean onDuty(GolemHandle handle) {
    return handle.state().mode() == GolemMode.FOLLOW || Golems.runs(handle, GolemCoreType.GUARDIAN);
  }

  /** Who struck the player, until when the recovery jump can answer it, and the recovery window. */
  private record Struck(LivingRef attacker, long until, long window) {
  }

  /** A golem's pending answer: whom it hits, for whom, at what level, and until when. */
  private record Reply(UUID target, UUID owner, int level, long until) {
  }

  @ConfigDescription("When your dodge or recovery jump saves you, your nearest golem charges the attacker and hits it harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you within which a golem answers at levels 1, 2 and 3.", impact = "Higher values send golems from farther away.")
    double[] radiusByLevel = {16D, 20D, 24D};
    @ConfigDoc(value = "Extra damage of the golem's next hit on the attacker at levels 1, 2 and 3. 0.6 is 60% more.", impact = "Higher values hit harder.")
    double[] bonusByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Time each golem waits between two answers, in milliseconds.", impact = "Lower values let one golem answer a volley more often.")
    long golemCooldownMillis = 4_000L;
    @ConfigDoc(value = "Time the golem's harder hit waits for, in milliseconds.", impact = "Higher values give a slow golem longer to arrive.")
    long windowMillis = 5_000L;
    @ConfigDoc(value = "Ticks of Speed the answering golem gets.", impact = "Higher values keep it fast for longer.")
    int speedTicks = 60;
    @ConfigDoc(value = "Speed amplifier of the answering golem; 1 is Speed II.", impact = "Higher values get it there faster.")
    int speedAmplifier = 1;
    @ConfigDoc(value = "Blocks the harder hit knocks the attacker away from you.", impact = "Higher values knock it farther.")
    double knockbackBlocks = 3D;
    @ConfigDoc(value = "Sideways speed per block of knockback, in blocks per tick.", impact = "Higher values push farther per block.")
    double knockbackSpeedPerBlock = 0.16D;
    @ConfigDoc(value = "Upward speed of the knocked attacker.", impact = "Higher values lift it off its feet.")
    double knockbackLift = 0.35D;
  }
}
