package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * TragOul leading Axes, second ability: the landing smash of a Worldsplitter throw reels every creature it hit toward
 * you along the axe's way home, draining each into you through Crimson Tide and shredding it, so the next cleave
 * finds them all in its arc.
 */
public final class RedReturn extends PairAbility<RedReturn.Config> {
  private static final Set<Id> DRAIN_ONLY = Set.of(Id.minecraft("ravager"), Id.minecraft("iron_golem"));
  private static final Id GROUND = Id.minecraft("dirt");
  private static final Id DRINK = Id.minecraft("entity.generic.drink");

  private Subscription landingHook = Subscription.NONE;

  public RedReturn(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(Worldsplitter.ID, CrimsonTide.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().drainByLevel, level), 0), 1);
    statLore(v, Format.duration(cooldownMillis(level), 0), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    landingHook = Worldsplitter.onImpact(new Worldsplitter.ThrowListener() {
      @Override
      public void landed(PlayerRef owner, Loc impact, List<LivingRef> smashed) {
        RedReturn.this.landed(owner, impact, smashed);
      }
    });
  }

  /** A Worldsplitter smash at {@code impact} hit {@code smashed}: reels what it may and starts the cooldown. */
  void landed(PlayerRef owner, Loc impact, List<LivingRef> smashed) {
    if (getActiveLevel(owner) > 0 && !smashed.isEmpty()) {
      fire(owner, null, impact, false, new Smash(impact, List.copyOf(smashed)));
    }
  }

  @Override
  public void unregister() {
    landingHook.cancel();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    Smash smash = context(Smash.class);
    if (smash == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    List<LivingRef> reeled = new ArrayList<>();
    int drained = 0;
    boolean voiced = false;
    for (LivingRef target : smash.victims()) {
      if (!eligible(player, target)) {
        continue;
      }
      boolean pulled = !(target instanceof PlayerRef) && pullable(player, target);
      double drain = target instanceof PlayerRef ? byLevel(getConfig().playerDrainByLevel, level)
          : byLevel(getConfig().drainByLevel, level);
      drain(player, target, drain, !(target instanceof PlayerRef));
      drained++;
      if (pulled) {
        reeled.add(target);
        pull(player, target, getConfig().pullTicks);
      }
      cue(player, smash.impact(), target, !voiced);
      voiced = true;
    }
    if (drained == 0) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "tragoul.red-return.reeled", reeled.size());
    return Outcome.QUIET;
  }

  private boolean eligible(PlayerRef player, LivingRef target) {
    if (target.isDead() || !target.isValid() || target.uuid().equals(player.uuid())) {
      return false;
    }
    return target instanceof PlayerRef ? TargetRules.harmable(this, player, target)
        : !TargetRules.claimed(target) && TargetRules.harmable(this, player, target);
  }

  private boolean pullable(PlayerRef player, LivingRef target) {
    return !TargetRules.isBoss(target) && !DRAIN_ONLY.contains(target.type()) && TargetRules.movable(player, target);
  }

  private void drain(PlayerRef player, LivingRef target, double damage, boolean shred) {
    boolean farmed = Mutations.farmed(player, target);
    AdaptApi.scheduler().runEntity(target, () -> {
      if (!target.isValid() || target.isDead() || !AdaptationDamageTargets.allows(target, false)
          || !canDamageTarget(player, target)) {
        return;
      }
      double before = target.health();
      AbilityDamage.deal(target, damage, player);
      double taken = Math.max(0D, before - (target.isDead() ? 0D : target.health()));
      if (taken > 0D) {
        AdaptApi.scheduler().runEntity(player, () -> {
          CrimsonTide tide = ThornsHits.tide();
          if (tide != null && player.isOnline() && !player.isDead()) {
            tide.siphon(player, taken, farmed);
          }
        });
      }
      SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
      if (shred && cleave != null && !target.isDead()) {
        cleave.shred(player, target, 1);
      }
    });
  }

  /** Sets the mob's velocity toward a spot in front of the player each tick, and stops when a wall is in the way. */
  private void pull(PlayerRef player, LivingRef target, int ticksLeft) {
    AdaptApi.scheduler().runEntity(target, () -> {
      if (ticksLeft <= 0 || !target.isValid() || target.isDead() || !player.isOnline()) {
        return;
      }
      Vec3 at = target.location().position();
      Vec3 feet = player.location().position();
      Vec3 flat = new Vec3(at.x() - feet.x(), 0D, at.z() - feet.z());
      Vec3 stop = flat.lengthSquared() < 1.0E-6D ? feet
          : feet.add(flat.normalize().multiply(getConfig().stopDistance));
      Vec3 to = new Vec3(stop.x() - at.x(), stop.y() - at.y(), stop.z() - at.z());
      double left = Math.hypot(to.x(), to.z());
      if (left <= getConfig().arriveDistance) {
        return;
      }
      double step = Math.min(getConfig().maxSpeed, left / ticksLeft);
      Vec3 heading = new Vec3(to.x() / left, 0D, to.z() / left);
      Vec3 chest = at.add(0D, target.height() * 0.5D, 0D);
      if (target.location().world().rayTraceBlock(chest, heading, step + 0.6D, false) != null) {
        return;
      }
      Vec3 now = target.velocity();
      double lift = Math.max(now.y(), Math.min(getConfig().maxLift, Math.max(0D, to.y()) / ticksLeft));
      target.setVelocity(new Vec3(heading.x() * step, lift, heading.z() * step));
      pull(player, target, ticksLeft - 1);
    }, 1L);
  }

  private void cue(PlayerRef player, Loc impact, LivingRef target, boolean voiced) {
    Loc at = target.location().add(0D, target.height() * 0.5D, 0D);
    TragoulCues.play(this, at, TragOulDeclarations.CUE_RED_RETURN,
        FxArgs.builder().entity("mob", target.uuid()).entity("player", player.uuid())
            .vector("from", impact.position()).integer("ticks", getConfig().pullTicks)
            .flag("voice", voiced).build(), FxPriority.COMBAT, player, (FxEmitter fx) -> {
          Vec3 chest = player.location().position().add(0D, 1D, 0D);
          fx.line(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 0.8F), chest.x(), chest.y(), chest.z(), 10)
              .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(GROUND)), 4, 0D, -0.4D, 0D, 0.3D, 0.05D);
          if (voiced) {
            fx.chord(Sounds.ITEM_TRIDENT_RETURN, 0.7F, 0.6F, DRINK, 0.3F, 0.8F);
          }
        });
  }

  private record Smash(Loc impact, List<LivingRef> victims) {
  }

  @ConfigDescription("A Worldsplitter landing smash reels everything it hit toward you, draining each into you and shredding its armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health drained from each reeled creature into you, through Crimson Tide, at levels 1, 2 and 3.", impact = "Higher values heal more per creature.")
    double[] drainByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Health drained from a player the smash hit, at levels 1, 2 and 3.", impact = "Higher values make a throw into a player hurt more.")
    double[] playerDrainByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Ticks the pull lasts.", impact = "Higher values give a slower pull that reaches farther.")
    int pullTicks = 8;
    @ConfigDoc(value = "Blocks in front of you where reeled creatures are left.", impact = "Higher values leave them farther from your cleave.")
    double stopDistance = 2D;
    @ConfigDoc(value = "Horizontal distance from the stop point at which a creature counts as arrived.", impact = "Higher values end the pull sooner.")
    double arriveDistance = 0.4D;
    @ConfigDoc(value = "Fastest horizontal speed of the pull, in blocks per tick.", impact = "Higher values drag distant creatures in faster.")
    double maxSpeed = 1.6D;
    @ConfigDoc(value = "Most upward speed the pull adds, in blocks per tick.", impact = "Higher values lift creatures over small steps.")
    double maxLift = 0.25D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
