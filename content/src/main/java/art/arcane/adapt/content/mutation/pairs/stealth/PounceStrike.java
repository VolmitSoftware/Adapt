package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityWallLatch;
import art.arcane.adapt.content.adaptation.stealth.StealthExecution;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Agility, third ability: a hit landed unseen within a moment of an air dash or of letting go of a wall
 * kills outright like Death Mark, on mobs up to a raised health cap.
 */
public final class PounceStrike extends PairAbility<PounceStrike.Config> {
  private final Map<UUID, Long> pounces = new ConcurrentHashMap<>();
  private final AgilityWallLatch latch = new AgilityWallLatch(this, new ConcurrentHashMap<UUID, BlockRef>());

  public PounceStrike(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().capScaleByLevel, level), 2) + "x", 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    Loc to = e.to();
    if (to == null || player.isOnGround()) {
      return;
    }
    double dx = to.x() - e.from().x();
    double dz = to.z() - e.from().z();
    if ((dx * dx) + (dz * dz) >= getConfig().dashStep * getConfig().dashStep && getActiveLevel(player) > 0) {
      pounces.put(player.uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking() && !player.isOnGround() && getActiveLevel(player) > 0 && latch.findWall(player) != null) {
      pounces.put(player.uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    Long at = pounces.get(player.uuid());
    if (at == null || System.currentTimeMillis() - at > getConfig().windowMillis
        || !StealthExecution.isExecutable(player, combat.target()) || !StealthKit.unseenBy(player, combat.target())) {
      return;
    }
    fire(player, combat.target(), combat.target().location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pounces.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    DeathMark mark = StealthKit.enabled(DeathMark.ID, DeathMark.class);
    int markLevel = mark == null ? 0 : mark.getActiveLevel(player);
    if (e == null || target == null || markLevel <= 0) {
      return Outcome.MISSED;
    }
    double cap = mark.getHealthCap(markLevel);
    double health = StealthExecution.maxHealth(target);
    if (health <= cap || health > cap * byLevel(getConfig().capScaleByLevel, use.level())) {
      return Outcome.MISSED;
    }
    pounces.remove(player.uuid());
    StealthExecution.applyExecutionDamage(e, target.health());
    fx(target.location().add(0, 1, 0), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .burst(Particles.SCULK_SOUL, 12, 0.4D)
        .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D);
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    pounces.clear();
    super.unregister();
  }

  @ConfigDescription("An unseen hit just after an air dash or a wall release kills mobs above Death Mark's health cap.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far past Death Mark's health cap a pounce can kill, at levels 1, 2 and 3, as a multiple of the cap.", impact = "Higher values let pounces kill tougher mobs.")
    double[] capScaleByLevel = {1.25D, 1.5D, 1.75D};
    @ConfigDoc(value = "How long after a dash or wall release the hit must land, in milliseconds.", impact = "Higher values give more time to strike.")
    long windowMillis = 1_000L;
    @ConfigDoc(value = "Horizontal blocks per move, while airborne, that count as an air dash.", impact = "Lower values let ordinary jumps count.")
    double dashStep = 0.55D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 9_000L};
    }
  }
}
