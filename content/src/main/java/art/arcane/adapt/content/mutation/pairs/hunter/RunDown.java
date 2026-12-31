package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RecentStep;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Agility, second ability: a melee hit landed at a sprint keeps the run going (Slipstream counts it as
 * carried and the vanilla brake is undone next tick) and ramps Apex Predator one stack faster; at Slipstream's top
 * speed it hits harder, and a kill there carries half the ramp to the next creature.
 */
public final class RunDown extends PairAbility<RunDown.Config> {
  /** How long after the killing hit its death still counts as a full-speed kill. */
  private static final long KILL_MATCH_MILLIS = 1_000L;
  private final RecentStep steps = new RecentStep(playerState());
  private final Map<UUID, UUID> sprintHits = playerState();
  private final Map<UUID, FullSpeedHit> fullSpeedHits = playerState();
  private final Map<UUID, Carry> carries = playerState();
  private Subscription stepBonus = Subscription.NONE;

  public RunDown(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    requires(Slipstream.ID, ApexPredator.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().extraStacks, 1);
    statLore(v, Format.pc(byLevel(getConfig().fullSpeedBonusByLevel, level), 0), 2);
    statLore(v, Format.pc(getConfig().carryShare, 0), 3);
    statLore(v, Format.duration(getConfig().carryMillis, 1), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    stepBonus = ApexPredator.stepBonus(this::extraStacks);
  }

  @Override
  public void unregister() {
    stepBonus.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      steps.record(e);
    }
  }

  /** Before Apex Predator counts it: a melee hit landed while the server still holds the swing's sprint. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.LOW)
  public void sprintHit(EntityDamageByEntityEvent e) {
    if (!e.isCancelled() && e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef player
        && player.isSprinting() && e.entity() instanceof LivingRef && getActiveLevel(player) > 0) {
      fire(player, e.entity(), null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    Slipstream stream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    if (e == null || stream == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    EntityRef target = e.entity();
    boolean full = stream.atFullSpeed(player);
    stream.carry(player, getConfig().carryMillis);
    stream.bump(player, getConfig().buildSteps);
    restore(player, stream);
    if (!(target instanceof PlayerRef)) {
      sprintHits.put(player.uuid(), target.uuid());
      if (full) {
        e.setDamage(e.damage() * (1D + byLevel(getConfig().fullSpeedBonusByLevel, use.level())));
        fullSpeedHits.put(player.uuid(), new FullSpeedHit(target.uuid(), System.currentTimeMillis()));
      }
    }
    cue(player, new FxCue(HunterPairCues.RUN_DOWN, FxArgs.builder().flag("full", full)
            .vector("direction", target.location().position().subtract(player.location().position())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
          emitter.particle(Particles.CLOUD, 3, 0D, 0.1D, 0D, 0.15D, 0.02D);
          if (full) {
            emitter.particle(Particles.SWEEP_ATTACK, 1, 0D, 1.0D, 0D, 0D, 0D)
                .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.7F, 1.2F);
          }
        });
    addStat(player, "hunter.run-down.sprint-hits", 1);
    return Outcome.QUIET;
  }

  /** Next tick, puts back the ground speed the player ran at before the hit, held to Slipstream's top speed. */
  private void restore(PlayerRef player, Slipstream stream) {
    Vec3 step = steps.step(player);
    double speed = Math.hypot(step.x(), step.z());
    if (speed < 1.0E-4D) {
      return;
    }
    double top = getConfig().sprintBlocksPerTick * (1D + stream.getMaximumSpeedBonus(stream.getActiveLevel(player)));
    Vec3 kept = step.multiply(Math.min(speed, top) / speed);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline()) {
        player.setVelocity(new Vec3(kept.x(), player.velocity().y(), kept.z()));
      }
    }, 1);
  }

  /** Apex Predator's extra stacks for this ability's sprint hit on a creature; 0 otherwise. */
  private int extraStacks(PlayerRef player, EntityRef target) {
    UUID hit = sprintHits.get(player.uuid());
    if (hit == null || !hit.equals(target.uuid())) {
      return 0;
    }
    return HunterBigGameHunter.isLargeQuarry(target) ? getConfig().bigGameExtraStacks : getConfig().extraStacks;
  }

  /** After the hit: the sprint mark is spent, and a carried ramp that just landed on a new creature shows its thread. */
  @Handle(priority = EventPriority.MONITOR)
  public void landed(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player)) {
      return;
    }
    sprintHits.remove(player.uuid());
    Carry carry = carries.get(player.uuid());
    if (carry == null || e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK
        || carry.from().equals(e.entity().uuid()) || e.entity() instanceof PlayerRef) {
      return;
    }
    carries.remove(player.uuid());
    if (System.currentTimeMillis() > carry.until()) {
      return;
    }
    Loc to = FxAnchors.contact(e.entity(), player.location());
    cue(carry.at(), new FxCue(HunterPairCues.RUN_DOWN_CARRY, FxArgs.builder().vector("to", to.position())
            .integer("stacks", carry.stacks()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .line(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), to.x(), to.y(), to.z(), 8));
  }

  /** A kill made by a full-speed sprint hit carries half the ramp to the next creature hit in the window. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || victim instanceof PlayerRef) {
      return;
    }
    FullSpeedHit hit = fullSpeedHits.remove(killer.uuid());
    ApexPredator apex = HunterKit.apex(killer);
    long now = System.currentTimeMillis();
    if (hit == null || apex == null || !hit.target().equals(victim.uuid()) || now - hit.at() > KILL_MATCH_MILLIS
        || getActiveLevel(killer) <= 0) {
      return;
    }
    int stacks = apex.ramps.stacks(killer.uuid(), victim.uuid(), apex.getDecayMillis(), now);
    int carried = (int) Math.floor(stacks * getConfig().carryShare);
    if (carried <= 0) {
      return;
    }
    HunterRamp.remember(killer, null, carried, getConfig().carryWindowMillis);
    carries.put(killer.uuid(), new Carry(victim.uuid(),
        victim.location().add(0D, victim.height() * 0.5D, 0D), carried, now + getConfig().carryWindowMillis));
    addStat(killer, "hunter.run-down.carries", 1);
  }

  private record FullSpeedHit(UUID target, long at) {
  }

  private record Carry(UUID from, Loc at, int stacks, long until) {
  }

  @ConfigDescription("Sprint hits keep your run and Slipstream's speed, ramp Apex Predator faster, and at full speed hit harder and carry the ramp past a kill.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a sprint hit keeps Slipstream's run counted as carried, in milliseconds.", impact = "Higher values give more time to sprint again before the speed resets.")
    long carryMillis = 1_500L;
    @ConfigDoc(value = "Slipstream build steps each sprint hit adds.", impact = "Higher values reach top speed in fewer hits.")
    int buildSteps = 1;
    @ConfigDoc(value = "Extra Apex Predator stacks a sprint hit adds on a creature.", impact = "Higher values ramp faster.")
    int extraStacks = 1;
    @ConfigDoc(value = "Extra Apex Predator stacks a sprint hit adds on big game.", impact = "Higher values ramp faster on big game.")
    int bigGameExtraStacks = 2;
    @ConfigDoc(value = "Extra damage of a sprint hit at Slipstream's top speed at levels 1, 2 and 3.", impact = "Higher values hit harder at full speed.")
    double[] fullSpeedBonusByLevel = {0.08D, 0.12D, 0.16D};
    @ConfigDoc(value = "Share of the ramp a full-speed kill carries to the next creature.", impact = "Higher values carry more of the ramp.")
    double carryShare = 0.5D;
    @ConfigDoc(value = "How long a carried ramp waits for the next creature hit, in milliseconds.", impact = "Higher values give more time to reach the next creature.")
    long carryWindowMillis = 3_000L;
    @ConfigDoc(value = "Sprinting ground speed the restored speed is scaled from, in blocks per tick.", impact = "Higher values let a sprint hit put back more speed.")
    double sprintBlocksPerTick = 0.2806D;
  }
}
