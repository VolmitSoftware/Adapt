package art.arcane.adapt.content.adaptation.stealth.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthExecution;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthPockets;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;


/**
 * Assassinate and Cutpurse fused: a strike while the target cannot see you kills a mob under the health cap outright;
 * a mob it cannot kill is robbed instead.
 */
public class DeathMark extends SkillUpgrade<DeathMark.Config> {
  public static final Id ID = Id.adapt("stealth/upgrade/death_mark");

  private static final int SIGIL_GRACE_TICKS = 20;
  private static final int SHATTER_TICKS = 12;
  private static final double SIGIL_LIFT = 0.3D;
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private static final StealthFx.WoundSounds EXECUTE_SOUNDS = new StealthFx.WoundSounds(0.65F, 0.65F, 0.45F, 0.55F);

  private static final List<OutcomeListener> OUTCOME_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<PlayerRef, LivingRef>> EXECUTE_LISTENERS = new CopyOnWriteArrayList<>();
  private static final Map<Id, CapModifier> CAP_MODIFIERS = new ConcurrentHashMap<>();
  private static final Map<Id, BiPredicate<PlayerRef, EntityDamageByEntityEvent>> CURRENT_HEALTH_TESTS =
      new ConcurrentHashMap<>();

  private final Cooldowns cooldowns = cooldowns();
  private final Map<UUID, Opening> openings = playerState();
  private final StealthPockets pockets = new StealthPockets((PlayerRef thief, Loc from) -> {
    addStat(thief, "stealth.death-mark.pockets-picked", 1);
    cue(from.add(0, 1.0D, 0), FxCue.of(StealthDeclarations.cue("pilfer")), FxPriority.TRAIL, FxKind.AESTHETIC, thief,
          (FxEmitter fx) -> fx.only(thief).sound(Sounds.ENTITY_ITEM_PICKUP, 0.19F, 1.46F));
  });

  public DeathMark() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("black_dye"));
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getHealthCap(level), 0), 1);
    statLore(v, Format.duration(getCooldownMillis(level), 1), 2);
    statLore(v, getLootStacks(level), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    MeleeContext combat = resolveMeleeContext(e);
    if (combat == null) {
      return;
    }

    PlayerRef attacker = combat.attacker();
    LivingRef target = combat.target();
    StealthCore stealth = StealthCore.of(getSkill());
    if (stealth == null || !StealthExecution.isExecutable(attacker, target)
        || StealthExecution.isExcluded(target, attacker.uuid())) {
      return;
    }
    boolean opened = opened(attacker, target);
    if (!(opened || stealth.unseenByDetection(attacker, target))) {
      return;
    }
    judge(attacker, target, combat.level(), e, opened);
  }

  /**
   * Runs the execute-or-steal rules on a hit the melee handler skips, such as an arrow: the hit must be unseen, an
   * opening, or a shot {@link StealthCore#markUnseenShot} stamped. True when the target was executed or robbed.
   */
  public boolean strike(PlayerRef player, LivingRef target, EntityDamageByEntityEvent hit) {
    int level = getActiveLevel(player);
    StealthCore stealth = StealthCore.of(getSkill());
    if (level <= 0 || stealth == null || hit == null || !StealthExecution.isExecutable(player, target)
        || StealthExecution.isExcluded(target, player.uuid())) {
      return false;
    }
    boolean opened = opened(player, target);
    boolean unseen = opened || (hit.damager() instanceof ProjectileRef arrow && StealthCore.unseenShot(arrow))
        || stealth.unseenByDetection(player, target);
    if (!unseen) {
      return false;
    }
    Outcome outcome = judge(player, target, level, hit, opened);
    return outcome == Outcome.EXECUTED || outcome == Outcome.STOLE;
  }

  private Outcome judge(PlayerRef attacker, LivingRef target, int level, EntityDamageByEntityEvent e, boolean opened) {
    StealthCore.creditUnseenHit(attacker, target, e.dispatchId());
    double cap = capAt(attacker, target, level);
    double maxHealth = StealthExecution.maxHealth(target);
    boolean current = usesCurrentHealth(attacker, e);
    double measured = current ? target.health() : maxHealth;
    Outcome outcome = Outcome.OVER_CAP;
    if (measured > 0D && measured <= cap) {
      outcome = Outcome.COOLING;
      if (StealthExecution.execute(attacker, target, current ? Math.max(cap, maxHealth) : cap, false, true, e)) {
        outcome = Outcome.EXECUTED;
        StealthFx.wound(this, StealthDeclarations.cue("death_mark_execute"), attacker, target, EXECUTE_SOUNDS, 3, 3);
        if (opened) {
          shatter(attacker, target);
        }
        addStat(attacker, "stealth.death-mark.executions", 1);
        for (BiConsumer<PlayerRef, LivingRef> listener : EXECUTE_LISTENERS) {
          listener.accept(attacker, target);
        }
      }
    }

    if (outcome != Outcome.EXECUTED && target instanceof MobRef mob && !Mutations.farmed(attacker, target)
        && pockets.steal(attacker, mob, (float) getConfig().lootQuality, getLootStacks(level))) {
      xpOn(attacker, mob, getConfig().xpOnSteal);
      outcome = Outcome.STOLE;
    }
    for (OutcomeListener listener : OUTCOME_LISTENERS) {
      listener.outcome(attacker, target, outcome, e);
    }
    return outcome;
  }

  /**
   * The Death Mark side of {@link StealthExecution#execute}: unless {@code skipCooldown} the cooldown must be ready and
   * restarts, and {@code xp} pays the execution XP. A player without Death Mark has no cooldown and earns nothing.
   */
  public boolean spendExecution(PlayerRef player, LivingRef target, boolean skipCooldown, boolean xp) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return true;
    }
    if (!skipCooldown) {
      long cooldown = getCooldownMillis(level);
      if (!cooldowns.isReady(player.uuid(), cooldown)) {
        return false;
      }
      cooldowns.mark(player.uuid(), cooldown);
    }
    if (xp) {
      xpOn(player, target, getConfig().xpOnExecution);
    }
    return true;
  }

  /** Reports every hit Death Mark judged, from inside its {@code HIGHEST} handler, so a listener may still change it. */
  public static Subscription onOutcome(OutcomeListener listener) {
    OUTCOME_LISTENERS.add(listener);
    return () -> OUTCOME_LISTENERS.remove(listener);
  }

  /** Calls {@code listener} with the player and creature each time Death Mark's own strike executes one. */
  public static Subscription onExecute(BiConsumer<PlayerRef, LivingRef> listener) {
    EXECUTE_LISTENERS.add(listener);
    return () -> EXECUTE_LISTENERS.remove(listener);
  }

  /** Runs the health cap through {@code modifier} for Death Mark and {@link StealthExecution#cap}; claimed targets skip it. */
  public static Subscription capModifier(Id source, CapModifier modifier) {
    CAP_MODIFIERS.put(source, modifier);
    return () -> CAP_MODIFIERS.remove(source, modifier);
  }

  /** While any test holds for a hit, Death Mark weighs the target's current health against the cap. */
  public static Subscription currentHealthTest(Id source, BiPredicate<PlayerRef, EntityDamageByEntityEvent> useCurrentHealth) {
    CURRENT_HEALTH_TESTS.put(source, useCurrentHealth);
    return () -> CURRENT_HEALTH_TESTS.remove(source, useCurrentHealth);
  }

  /** The player's live cap for {@code target} after every modifier; 0 without Death Mark. */
  public double cap(PlayerRef player, LivingRef target) {
    int level = getActiveLevel(player);
    return level <= 0 ? 0D : capAt(player, target, level);
  }

  private double capAt(PlayerRef player, LivingRef target, int level) {
    double cap = getHealthCap(level);
    if (TargetRules.claimed(target)) {
      return cap;
    }
    for (CapModifier modifier : CAP_MODIFIERS.values()) {
      double next = modifier.cap(player, target, cap);
      if (Double.isFinite(next)) {
        cap = Math.max(0D, next);
      }
    }
    return cap;
  }

  private static boolean usesCurrentHealth(PlayerRef player, EntityDamageByEntityEvent hit) {
    for (BiPredicate<PlayerRef, EntityDamageByEntityEvent> test : CURRENT_HEALTH_TESTS.values()) {
      if (test.test(player, hit)) {
        return true;
      }
    }
    return false;
  }

  /** Cuts the remaining cooldown by {@code share}, never ending it outright. */
  public void reduceCooldown(PlayerRef player, double share) {
    long cooldown = getCooldownMillis(Math.max(1, getActiveLevel(player)));
    long remaining = cooldowns.remaining(player.uuid(), cooldown);
    if (remaining <= 1L || !(share > 0D)) {
      return;
    }
    long cut = Math.min(remaining - 1L, Math.round(remaining * Math.min(1D, share)));
    cooldowns.shorten(player.uuid(), cooldown, cut);
  }

  public void resetCooldown(PlayerRef player) {
    cooldowns.clear(player.uuid());
  }

  /**
   * Makes the player's first hit on {@code target} within {@code windowMillis} an opening strike, seen or not; does
   * nothing for a player without Death Mark.
   */
  public void open(PlayerRef player, LivingRef target, long windowMillis) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    FxAttach sigil = Fx.attachOwn(this, player, new FxCue(StealthDeclarations.cue("death_mark_sigil"), FxArgs.builder()
        .entity("target", target.uuid()).number("height", target.height()).build()), FxKind.AESTHETIC);
    Opening opening = new Opening(target.uuid(), AdaptApi.clock().millis() + windowMillis, sigil);
    end(openings.put(player.uuid(), opening));
    if (sigil.active()) {
      if (!AdaptApi.scheduler().runEntity(player, () -> expire(player, opening),
          (int) (windowMillis / 50L) + SIGIL_GRACE_TICKS)) {
        sigil.end();
      }
      return;
    }
    fx(head(target), FxPriority.COMBAT, FxKind.AESTHETIC, player).only(player)
        .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(TINTED_GLASS)), 3, 0D, 0D, 0D, 0.08D, 0D);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    end(openings.remove(e.player().uuid()));
  }

  private void expire(PlayerRef player, Opening opening) {
    openings.remove(player.uuid(), opening);
    opening.sigil().end();
  }

  private static void end(@Nullable Opening opening) {
    if (opening != null) {
      opening.sigil().end();
    }
  }

  /** The sigil breaks: the attacker alone sees it split into tinted glass falling off the dying body. */
  private void shatter(PlayerRef attacker, LivingRef target) {
    Loc head = head(target);
    FxAttach shatter = Fx.attachOwn(this, attacker, new FxCue(StealthDeclarations.cue("death_mark_shatter"),
        FxArgs.builder().entity("target", target.uuid()).number("height", target.height())
            .vector("head", target.location().add(0D, target.height(), 0D).position()).build()), FxKind.AESTHETIC);
    if (shatter.active()) {
      if (!AdaptApi.scheduler().runEntity(attacker, shatter::end, SHATTER_TICKS)) {
        shatter.end();
      }
      return;
    }
    fx(head, FxPriority.COMBAT, FxKind.AESTHETIC, attacker).only(attacker)
        .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(TINTED_GLASS)), 4, 0D, 0D, 0D, 0.12D, 0D)
        .sound(Sounds.BLOCK_GLASS_BREAK, 0.4F, 0.6F);
  }

  private static Loc head(LivingRef target) {
    return target.location().add(0D, target.height() + SIGIL_LIFT, 0D);
  }

  private boolean opened(PlayerRef attacker, LivingRef target) {
    Opening opening = openings.get(attacker.uuid());
    if (opening == null) {
      return false;
    }
    if (AdaptApi.clock().millis() > opening.until()) {
      if (openings.remove(attacker.uuid(), opening)) {
        opening.sigil().end();
      }
      return false;
    }
    if (!opening.target().equals(target.uuid()) || !openings.remove(attacker.uuid(), opening)) {
      return false;
    }
    opening.sigil().update(FxArgs.builder().entity("target", target.uuid()).number("height", target.height())
        .flag("shattered", true).build());
    opening.sigil().end();
    return true;
  }

  public double getHealthCap(int level) {
    return getConfig().healthCapBase + (level * getConfig().healthCapPerLevel);
  }

  long getCooldownMillis(int level) {
    return (long) Math.max(getConfig().minimumCooldownMillis,
        getConfig().cooldownMillisBase - (level * getConfig().cooldownMillisPerLevel));
  }

  int getLootStacks(int level) {
    return Math.max(1, getConfig().lootStacksBase + level);
  }

  private record Opening(UUID target, long until, FxAttach sigil) {
  }

  public enum Outcome { EXECUTED, OVER_CAP, COOLING, STOLE }

  public interface OutcomeListener {
    void outcome(PlayerRef player, LivingRef target, Outcome outcome, EntityDamageByEntityEvent hit);
  }

  public interface CapModifier {
    double cap(PlayerRef player, LivingRef target, double cap);
  }

  @ConfigDescription("An unseen strike kills mobs under a health cap outright and robs the ones it cannot kill.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Highest max health a mob can have to die outright, before level scaling.", impact = "Higher values let you kill tougher mobs in one strike.")
    double healthCapBase = 30;
    @ConfigDoc(value = "Health cap added per level.", impact = "Higher values reward higher levels more.")
    double healthCapPerLevel = 15;
    @ConfigDoc(value = "Time between outright kills before level scaling, in milliseconds.", impact = "Higher values make outright kills rarer.")
    double cooldownMillisBase = 20000;
    @ConfigDoc(value = "Cooldown removed per level, in milliseconds.", impact = "Higher values let higher levels kill more often.")
    double cooldownMillisPerLevel = 4000;
    @ConfigDoc(value = "Shortest time between outright kills, in milliseconds.", impact = "Lower values allow more frequent kills.")
    double minimumCooldownMillis = 6000;
    @ConfigDoc(value = "Loot stacks taken from a robbed mob, before adding the level.", impact = "Higher values steal more at once.")
    int lootStacksBase = 0;
    @ConfigDoc(value = "Loot luck used when rolling stolen loot.", impact = "Higher values bias steals toward rarer drops.")
    double lootQuality = 2;
    @ConfigDoc(value = "Skill XP for each outright kill.", impact = "Higher values reward executions.")
    double xpOnExecution = 45;
    @ConfigDoc(value = "Skill XP for each robbed mob.", impact = "Higher values reward theft.")
    double xpOnSteal = 15;
  }
}
