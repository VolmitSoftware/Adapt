package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsDuelistsFocus;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/**
 * Swords leading Kinetics, second ability: in a duel, a foe that strikes you from inside your space is shoved back
 * out as Dead Zone shoves, and your next sword hit on it lands harder.
 */
public final class DuelistsSpace extends PairAbility<DuelistsSpace.Config> {
  /** The shove lands on the attacker's next tick: a hit with knockback slows its attacker right after the damage event. */
  private static final long SHOVE_DELAY_TICKS = 1L;
  private static final double SHOVE_DAMPING = 0.2D;
  private static final double SHOVE_LIFT = 0.25D;

  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();

  public DuelistsSpace(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("piston"));
    requires(SwordsDuelistsFocus.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().spaceBlocks, 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    spend(e);
    if (!(e.entity() instanceof PlayerRef victim) || !(e.damager() instanceof LivingRef attacker)
        || getActiveLevel(victim) <= 0 || !SwordsKit.isSword(victim.inventory().mainHand())) {
      return;
    }
    LivingRef foe = DuelHelpers.duelFoe(victim);
    if (foe == null || !foe.uuid().equals(attacker.uuid()) || !attacker.location().sameWorld(victim.location())
        || attacker.location().distance(victim.location()) > getConfig().spaceBlocks) {
      return;
    }
    if (canDamageTarget(victim, attacker) && fire(victim, attacker, attacker.location(), false)) {
      if (attacker instanceof PlayerRef) {
        e.setDamage(e.damage() * Math.clamp(getConfig().playerDamageShare, 0D, 1D));
      } else {
        e.setCancelled(true);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    marks.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef foe = use.target();
    if (foe == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Vec3 away = foe.location().position().subtract(player.location().position()).withY(0);
    away = away.lengthSquared() < 1.0E-6D ? new Vec3(0, 0, 1) : away.normalize();
    Vec3 shove = away.multiply(getConfig().shoveForce).withY(SHOVE_LIFT);
    AdaptApi.scheduler().runEntity(foe, () -> {
      if (foe.isValid()) {
        foe.setVelocity(foe.velocity().multiply(SHOVE_DAMPING).add(shove));
      }
    }, SHOVE_DELAY_TICKS);
    marks.put(player.uuid(), new Mark(foe.uuid(), System.currentTimeMillis() + getConfig().bonusWindowMillis));
    cue(player.location().add(0, 1, 0), new FxCue(SwordsDeclarations.CUE_DUELISTS_SPACE, FxArgs.builder().vector("direction", away).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0, 0)
        .particle(Particles.CLOUD, 4, 0.3D, 0.2D, 0.3D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  private void spend(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef attacker) || !marks.containsKey(attacker.uuid())) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    Mark mark = marks.get(attacker.uuid());
    if (combat == null || mark == null || !mark.foe().equals(combat.target().uuid())) {
      return;
    }
    marks.remove(attacker.uuid(), mark);
    if (mark.until() >= System.currentTimeMillis()) {
      e.setDamage(e.damage() * (1D + byLevel(getConfig().bonusByLevel, combat.level())));
    }
  }

  private record Mark(UUID foe, long until) {
  }

  @ConfigDescription("Turn aside a close duel strike, shove the foe back and counter with a stronger sword hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you inside which the duel foe's strike shoves it back out.", impact = "Higher values keep foes further away.")
    double spaceBlocks = 2D;
    @ConfigDoc(value = "Share of a player duelist's damage that gets through a ready shove.", impact = "Higher values let rival players hit harder.")
    double playerDamageShare = 0.5D;
    @ConfigDoc(value = "Push given to the shoved foe.", impact = "Higher values throw the foe further.")
    double shoveForce = 0.8D;
    @ConfigDoc(value = "Extra damage of your next sword hit on the shoved foe, at levels 1, 2 and 3.", impact = "Higher values make the follow up hit harder.")
    double[] bonusByLevel = {0.20D, 0.30D, 0.40D};
    @ConfigDoc(value = "Milliseconds after the shove in which your next sword hit gets the bonus.", impact = "Higher values give more time for the follow up.")
    long bonusWindowMillis = 3_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
