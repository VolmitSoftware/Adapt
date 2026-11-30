package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Blocking, first ability: your Shadow Decoy raises your shield. Arrows that hit it fly back at their
 * shooters, a few per decoy, and melee hits it takes build counter stacks that your next melee hit spends as extra
 * damage, as Counter Guard discharges.
 */
public final class ShieldedDecoy extends PairAbility<ShieldedDecoy.Config> {
  private final Map<UUID, Integer> reflected = new ConcurrentHashMap<>();
  private final Map<UUID, Guard> guards = new ConcurrentHashMap<>();

  public ShieldedDecoy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().reflectsByLevel, level), 1);
    statLore(v, byLevel(getConfig().hitsPerStackByLevel, level), 2);
    statLore(v, byLevel(getConfig().maxStacksByLevel, level), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e instanceof EntityDamageByEntityEvent hit)) {
      return;
    }
    if (hit.damager() instanceof PlayerRef attacker) {
      discharge(attacker, hit);
      return;
    }
    PlayerRef owner = StealthKit.online(StealthKit.decoyOwner(e.entity()));
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    fire(owner, null, e.entity().location(), false, hit);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    guards.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    PlayerRef owner = use.player();
    if (hit == null) {
      return Outcome.MISSED;
    }
    if (hit.damager() instanceof ProjectileRef arrow) {
      return reflect(owner, hit.entity(), arrow, hit.damage(), use.level());
    }
    if (!(hit.damager() instanceof MobRef)) {
      return Outcome.MISSED;
    }
    Guard guard = guards.computeIfAbsent(owner.uuid(), (UUID id) -> new Guard());
    synchronized (guard) {
      guard.hits++;
      if (guard.hits < byLevel(getConfig().hitsPerStackByLevel, use.level())) {
        return Outcome.MISSED;
      }
      guard.hits = 0;
      guard.stacks = Math.min(byLevel(getConfig().maxStacksByLevel, use.level()), guard.stacks + 1);
      guard.until = System.currentTimeMillis() + getConfig().stackMillis;
    }
    fx(owner.location().add(0, 1, 0), FxPriority.COMBAT, FxKind.FUNCTIONAL, owner).burst(Particles.CRIT, 3, 0.2D);
    return Outcome.INSTANT;
  }

  private Outcome reflect(PlayerRef owner, EntityRef decoy, ProjectileRef arrow, double damage, int level) {
    if (!(arrow.shooter() instanceof LivingRef shooter) || shooter instanceof PlayerRef || shooter.isDead()) {
      return Outcome.MISSED;
    }
    int used = reflected.getOrDefault(decoy.uuid(), 0);
    if (used >= byLevel(getConfig().reflectsByLevel, level) || !canDamageTarget(owner, shooter)) {
      return Outcome.MISSED;
    }
    if (reflected.size() > getConfig().maxRememberedDecoys) {
      reflected.clear();
    }
    reflected.put(decoy.uuid(), used + 1);
    shooter.damage(Math.max(1D, damage), owner);
    arrow.remove();
    fx(decoy.location().add(0, 1.2D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, owner)
        .line(Particles.CRIT, shooter.location().x(), shooter.location().y() + 1D, shooter.location().z(), 8);
    return Outcome.INSTANT;
  }

  private void discharge(PlayerRef attacker, EntityDamageByEntityEvent hit) {
    Guard guard = guards.get(attacker.uuid());
    if (guard == null || !(hit.entity() instanceof LivingRef)) {
      return;
    }
    int stacks;
    synchronized (guard) {
      stacks = System.currentTimeMillis() <= guard.until ? guard.stacks : 0;
      guard.stacks = 0;
    }
    guards.remove(attacker.uuid(), guard);
    if (stacks > 0) {
      hit.setDamage(hit.damage() + (stacks * getConfig().damagePerStack));
      fx(hit.entity().location().add(0, 1, 0), FxPriority.COMBAT, FxKind.AESTHETIC, attacker).burst(Particles.CRIT, 4 * stacks, 0.3D);
    }
  }

  @Override
  public void unregister() {
    reflected.clear();
    guards.clear();
    super.unregister();
  }

  private static final class Guard {
    private int hits;
    private int stacks;
    private long until;
  }

  @ConfigDescription("Your decoy reflects arrows and turns melee hits into counter stacks for your next hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Arrows each decoy sends back at levels 1, 2 and 3.", impact = "Higher values reflect more arrows.")
    int[] reflectsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Melee hits on the decoy per counter stack at levels 1, 2 and 3.", impact = "Lower values build stacks faster.")
    int[] hitsPerStackByLevel = {2, 1, 1};
    @ConfigDoc(value = "Most counter stacks held at levels 1, 2 and 3.", impact = "Higher values allow a bigger counter.")
    int[] maxStacksByLevel = {3, 4, 5};
    @ConfigDoc(value = "Extra damage per stack on your next melee hit.", impact = "Higher values make the counter hit harder.")
    double damagePerStack = 1.5D;
    @ConfigDoc(value = "How long stacks wait for your next hit, in milliseconds.", impact = "Higher values give you more time to counter.")
    long stackMillis = 10_000L;
    @ConfigDoc(value = "Decoys remembered for their reflect count before the record is cleared.", impact = "Bounds memory.")
    int maxRememberedDecoys = 1024;
  }
}
