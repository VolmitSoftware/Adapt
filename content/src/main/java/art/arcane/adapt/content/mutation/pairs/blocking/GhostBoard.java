package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairAbsorption;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Stealth, third ability: a ghostly buffer of absorption, as Ghost's Armor gives, refills quietly
 * while you hold your shield up. Hits the shield stops never reset it; only an unblocked hit pauses the refill.
 */
public final class GhostBoard extends PairAbility<GhostBoard.Config> {
  private final Map<UUID, Long> paused = playerState();
  private final Map<UUID, FxAttach> boards = playerState();

  public GhostBoard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
    setInterval(1000);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().refillPerSecondByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().maxBuffer, 0), 2);
    statLore(v, Format.f(byLevel(getConfig().visibleRange, level), 0), 3);
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile profile : learnedCandidates(now)) {
      PlayerRef p = profile.player();
      if (p != null) {
        AdaptApi.scheduler().runEntity(p, () -> refill(p, now));
      }
    }
  }

  private void refill(PlayerRef p, long now) {
    int level = getActiveLevel(p);
    if (level <= 0 || !usable() || !p.isBlocking() || !BlockingShields.held(this, p)) {
      endBoard(p);
      return;
    }
    if (now >= paused.getOrDefault(p.uuid(), 0L)) {
      double next = Math.min(getConfig().maxBuffer, p.absorption() + byLevel(getConfig().refillPerSecondByLevel, level));
      if (next > p.absorption()) {
        PairAbsorption.set(this, p, next);
      }
    }
    double fill = Math.max(0D, Math.min(1D, p.absorption() / getConfig().maxBuffer));
    if (fill <= 0D) {
      endBoard(p);
      return;
    }
    double min = byLevel(getConfig().visibleRange, level);
    for (EntityRef nearby : p.nearbyEntities(24D, 12D, 24D)) {
      if (nearby instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(p.uuid())
          && concealed(p, mob, min)) {
        LoseTarget.drop(mob);
      }
    }
    FxArgs args = FxArgs.builder().vector("direction", p.location().direction()).number("fill", fill).build();
    FxAttach board = boards.get(p.uuid());
    if (board == null) {
      board = Fx.attachOwn(this, p, new FxCue(BlockingDeclarations.CUE_GHOST_FILL, args), FxKind.AESTHETIC);
      boards.put(p.uuid(), board);
    } else {
      board.update(args);
    }
    if (!board.active()) {
      Vec3 shield = GuardFx.shieldOffset(p);
      fx(p.location(), FxPriority.AMBIENT, FxKind.AESTHETIC, p).only(p)
          .particle(Particles.WHITE_ASH, 1, shield.x(), shield.y(), shield.z(), 0.07D, 0.006D);
    }
  }

  /** Ends {@code p}'s board, if one is showing. */
  private void endBoard(PlayerRef p) {
    FxAttach board = boards.remove(p.uuid());
    if (board != null) {
      board.end();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef p && e.finalDamage() > 0D && getActiveLevel(p) > 0
        && !(e instanceof EntityDamageByEntityEvent byEntity && BlockingShields.blocker(this, byEntity) != null)) {
      paused.put(p.uuid(), System.currentTimeMillis() + getConfig().pauseMillis);
      endBoard(p);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void unseen(EntityTargetEvent e) {
    if (!(e.target() instanceof PlayerRef player) || player.absorption() <= 0D || !player.isBlocking()
        || !boards.containsKey(player.uuid()) || !usable() || !BlockingShields.held(this, player)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level > 0 && e.entity() instanceof MobRef mob && concealed(player, mob, byLevel(getConfig().visibleRange, level))) {
      e.setCancelled(true);
    }
  }

  private boolean concealed(PlayerRef player, MobRef mob, double min) {
    return mob.location().sameWorld(player.location()) && mob.location().distanceSquared(player.location()) > min * min
        && !LoseTarget.seesThrough(mob) && !TargetRules.isBoss(mob) && !TargetRules.claimed(mob);
  }

  @ConfigDescription("A ghostly absorption buffer refills while your shield is up; blocked hits never reset it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Absorption refilled each second while blocking at levels 1, 2 and 3.", impact = "Higher values refill the buffer faster.")
    double[] refillPerSecondByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Most absorption the buffer holds.", impact = "Higher values let it soak more.")
    double maxBuffer = 6D;
    @ConfigDoc(value = "Time an unblocked hit pauses the refill, in milliseconds.", impact = "Higher values make getting hit cost more.")
    long pauseMillis = 4_000L;
    @ConfigDoc(value = "Distance in blocks from which nearby enemies can see past the board.", impact = "Smaller values protect against closer enemies.")
    double[] visibleRange = {9D, 6D, 4D};
  }
}
