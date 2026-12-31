package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Hunter, first ability: every axe swing or Worldsplitter throw that connects adds one ramp stack of axe
 * damage, held a few seconds after the last hit and kept across target switches. Arc targets of the same swing add
 * nothing. With Apex Predator owned, its own ramp stops resetting on a target switch while an axe is held.
 */
public final class BloodUp extends PairAbility<BloodUp.Config> {
  private static final Id HEARTBEAT = Id.minecraft("entity.warden.heartbeat");
  private final Map<UUID, Ramp> ramps = new ConcurrentHashMap<>();

  public BloodUp(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    AxesKit.onImpact(Id.adapt("axes/pair/blood_up"), this::impact);
    Worldsplitter.shapeSmash(Id.adapt("axes/pair/blood_up"), (PlayerRef thrower, UUID axe, Worldsplitter.Smash smash) ->
        new Worldsplitter.Smash(smash.damage() * multiplier(thrower), smash.force(), smash.radius()));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().capByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().perStackByLevel, level), 0), 2);
  }

  /** The stacks the player holds now, 0 once the hold ran out. */
  public int stacks(PlayerRef player) {
    Ramp ramp = ramps.get(player.uuid());
    return ramp == null || AdaptApi.clock().millis() - ramp.lastHit() > getConfig().holdMillis ? 0 : ramp.stacks();
  }

  /** The damage factor the player's held stacks give an axe hit. */
  public double multiplier(PlayerRef player) {
    int level = getActiveLevel(player);
    return level <= 0 ? 1D : 1D + stacks(player) * byLevel(getConfig().perStackByLevel, level);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void holdApex(EntityDamageByEntityEvent e) {
    PlayerRef player = attacker(e.damager());
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    ApexPredator apex = owned(ApexPredator.ID, ApexPredator.class);
    if (apex != null && apex.isEnabled() && AxesKit.level(player, apex) > 0) {
      apex.ramps.holdOnSwitch(player.uuid(), AxesKit.countsAsAxe(player, player.inventory().mainHand()));
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void ramp(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit != null) {
      e.setDamage(e.damage() * multiplier(hit.attacker()));
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void landed(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit != null && counts(hit.attacker(), hit.target())) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false, new Hit(false, null));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null && !e.isCancelled()) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (impact.hitEntity() instanceof LivingRef target && getActiveLevel(player) > 0 && counts(player, target)) {
      fire(player, target, target.location(), false, new Hit(true, impact.axe()));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long now = AdaptApi.clock().millis();
    long tick = AdaptApi.clock().tick();
    int cap = byLevel(getConfig().capByLevel, use.level());
    Ramp old = ramps.get(player.uuid());
    boolean held = old != null && now - old.lastHit() <= getConfig().holdMillis;
    if (held && (hit.thrown() ? hit.axe().equals(old.axe()) : !old.thrown() && old.tick() == tick)) {
      return Outcome.MISSED;
    }
    int stacks = Math.min(cap, (held ? old.stacks() : 0) + 1);
    ramps.put(player.uuid(), new Ramp(stacks, now, tick, hit.thrown(), hit.axe()));
    addStat(player, "axes.blood-up.stacks", 1);
    show(player, stacks, cap);
    return Outcome.QUIET;
  }

  /** Hits on armor stands, claimed creatures (pets, villagers, named mobs) and farmed mobs never build the ramp. */
  private boolean counts(PlayerRef player, LivingRef target) {
    return !target.has(EntityTrait.ARMOR_STAND) && (target instanceof PlayerRef || !TargetRules.claimed(target))
        && !Mutations.farmed(player, target) && canDamageTarget(player, target);
  }

  private static PlayerRef attacker(EntityRef damager) {
    if (damager instanceof PlayerRef player) {
      return player;
    }
    return damager instanceof ProjectileRef projectile && projectile.shooter() instanceof PlayerRef shooter ? shooter : null;
  }

  /** A red pulse on the axe, brighter with each stack, under a heartbeat that quickens toward the cap. */
  private void show(PlayerRef player, int stacks, int cap) {
    double share = stacks / (double) Math.max(1, cap);
    cue(FxAnchors.hand(player, Hand.MAIN_HAND), new FxCue(AxesDeclarations.CUE_BLOOD_UP, FxArgs.builder()
            .number("stacks", stacks).number("cap", cap).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.5F + (float) share * 0.4F), 2 + stacks / 2, 0D, 0D, 0D,
                0.12D, 0D)
            .sound(HEARTBEAT, 0.5F, 0.8F + (float) share * 0.6F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID player = e.player().uuid();
    ramps.remove(player);
    ApexPredator apex = owned(ApexPredator.ID, ApexPredator.class);
    if (apex != null) {
      apex.ramps.holdOnSwitch(player, false);
    }
  }

  @Override
  public void unregister() {
    ramps.clear();
    super.unregister();
  }

  /** What landed: a melee swing, or the throw of axe {@code axe}. */
  private record Hit(boolean thrown, UUID axe) {
  }

  private record Ramp(int stacks, long lastHit, long tick, boolean thrown, UUID axe) {
  }

  @ConfigDescription("Every axe swing or throw that connects adds a damage stack that holds across target switches.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most stacks at levels 1, 2 and 3.", impact = "Higher values let the ramp climb further.")
    int[] capByLevel = {6, 8, 10};
    @ConfigDoc(value = "Axe damage each stack adds at levels 1, 2 and 3, as a share.", impact = "Higher values make each stack hit harder.")
    double[] perStackByLevel = {0.06D, 0.08D, 0.1D};
    @ConfigDoc(value = "Milliseconds the stacks hold after the last hit.", impact = "Higher values keep the ramp through longer gaps.")
    long holdMillis = 3_500L;
  }
}
