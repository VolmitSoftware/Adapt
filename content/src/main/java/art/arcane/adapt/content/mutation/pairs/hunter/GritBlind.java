package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClods;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophies;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.MobGoals;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Excavation, second ability: a clod Clod Hurler throws bursts into grit in the creature's face. It
 * drops you as its target and cannot take a new one beyond a few blocks, and your first melee hit or arrow on it while
 * it is blind starts your Apex Predator ramp partway up and counts as unseen.
 */
public final class GritBlind extends PairAbility<GritBlind.Config> {
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private final Map<UUID, Long> blinded = new ConcurrentHashMap<>();
  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

  public GritBlind(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("suspicious_sand"));
    requires(ExcavationClodHurler.ID, ApexPredator.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    ExcavationClods.route(getClass().getName(), this::struck);
  }

  @Override
  public void unregister() {
    blinded.clear();
    windows.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.duration(byLevel(c.blindTicksByLevel, level) * 50L, 1), 1);
    statLore(v, Format.pc(byLevel(c.rampShareByLevel, level), 0), 2);
  }

  void struck(ExcavationClods.Strike strike) {
    PlayerRef owner = strike.owner();
    if (getActiveLevel(owner) > 0) {
      fire(owner, strike.target(), strike.impact(), false, strike);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ExcavationClods.Strike strike = context(ExcavationClods.Strike.class);
    PlayerRef player = use.player();
    if (strike == null || !strike.target().isValid() || strike.target().isDead()
        || !TargetRules.harmable(this, player, strike.target())) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    LivingRef target = strike.target();
    long now = AdaptApi.clock().tick();
    Long last = blinded.get(target.uuid());
    if (last != null && now - last < c.perMobCooldownTicks) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int ticks = byLevel(c.blindTicksByLevel, level);
    if (target instanceof PlayerRef victim) {
      victim.addEffect(EffectInstance.of(BLINDNESS, c.playerBlindTicks, 0));
    } else if (!(target instanceof MobRef mob) || !MobGoals.blind(mob, ticks, c.maxTargetRange)) {
      return Outcome.MISSED;
    } else {
      StalkersTrail stalkers = HunterKit.stalkers(player);
      if (stalkers != null) {
        stalkers.refresh(player, mob);
      }
    }
    blinded.put(target.uuid(), now);
    long windowTicks = target instanceof PlayerRef ? c.playerBlindTicks : ticks;
    windows.put(target.uuid(), new Window(player.uuid(), now + windowTicks, byLevel(c.rampShareByLevel, level)));
    prune(now);
    cue(player, target, strike.block());
    addStat(player, "hunter.grit-blind.blinds", 1);
    return Outcome.QUIET;
  }

  /** The first melee hit or arrow of the blinder on the blind creature opens the ramp and marks the blow unseen. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDamageByEntityEvent e) {
    if (AbilityDamage.dealing() || !(e.causingEntity() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef victim)
        || (e.cause() != DamageCause.ENTITY_ATTACK && e.cause() != DamageCause.PROJECTILE)) {
      return;
    }
    Window window = windows.get(victim.uuid());
    long now = AdaptApi.clock().tick();
    if (window == null || !window.owner().equals(player.uuid()) || now >= window.until()
        || !windows.remove(victim.uuid(), window)) {
      return;
    }
    ApexPredator apex = HunterKit.apex(player);
    if (apex == null) {
      return;
    }
    int cap = apex.getRampCap(apex.getActiveLevel(player));
    int opened = Math.max(1, (int) Math.round(cap * window.share()));
    if (victim instanceof PlayerRef) {
      opened = Math.min(opened, getConfig().playerStackCap);
    }
    HunterRamp.openAt(player, victim, opened);
    HunterTrophies.markPrecise(player, victim, System.currentTimeMillis() + getConfig().preciseMillis);
  }

  private void prune(long now) {
    windows.values().removeIf((Window window) -> window.until() <= now);
    blinded.values().removeIf((Long at) -> now - at >= getConfig().perMobCooldownTicks);
  }

  private void cue(PlayerRef player, LivingRef target, Id block) {
    Loc at = FxAnchors.contact(target, player.location());
    cue(at, new FxCue(HunterPairCues.GRIT_BLIND, FxArgs.builder().id("block", block).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(block)), 14, 0D, 0.2D, 0D, 0.25D, 0.08D)
            .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 1.1F));
  }

  /** Who blinded a creature, until when, and the share of their ramp cap their first hit opens at. */
  private record Window(UUID owner, long until, double share) {
  }

  @ConfigDescription("Clods you hurl blind the creature they hit: it loses you, and your first hit on it starts with a share of your Apex Predator ramp.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a hit creature stays blind at levels 1, 2 and 3, in ticks.", impact = "Higher values keep creatures blind longer.")
    int[] blindTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Share of your Apex Predator cap the first hit opens at, at levels 1, 2 and 3.", impact = "Higher values open the ramp further up.")
    double[] rampShareByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Farthest a blind creature can take a new target, in blocks.", impact = "Higher values let blind creatures notice you from farther.")
    double maxTargetRange = 3D;
    @ConfigDoc(value = "Time before the same creature can be blinded again, in ticks.", impact = "Lower values allow blinding it more often.")
    long perMobCooldownTicks = 160L;
    @ConfigDoc(value = "How long a hit player is blind, in ticks.", impact = "Higher values blind players longer.")
    int playerBlindTicks = 20;
    @ConfigDoc(value = "Most Apex Predator stacks the opener builds on a player.", impact = "Higher values ramp players faster.")
    int playerStackCap = 2;
    @ConfigDoc(value = "How long a kill by the opening hit counts as precise, in milliseconds.", impact = "Higher values forgive a slower kill.")
    long preciseMillis = 2_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
