package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Blocking, third ability: each hit your shield blocks builds a guard stack, as Counter Guard does,
 * and the first Brickbat throw within a few seconds of a block spends them, each adding damage, and knocks its target
 * back. The stacks are this ability's own, since Counter Guard's work through Mirror Guard for mutated players.
 */
public final class ReturnBrick extends PairAbility<ReturnBrick.Config> {
  private final BrickbatHits hits = new BrickbatHits();
  private final Map<UUID, Long> blockedAt = playerState();
  private final Map<UUID, Integer> stacks = playerState();

  public ReturnBrick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerStackByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onBlocked(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef defender && defender.isBlocking() && getActiveLevel(defender) > 0) {
      int held = recentlyBlocked(defender) ? stacks.getOrDefault(defender.uuid(), 0) : 0;
      stacks.put(defender.uuid(), Math.min(getConfig().maxStacks, held + 1));
      blockedAt.put(defender.uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    BrickbatHits.Throw hit = BrickbatHits.of(e);
    if (hit != null && hit.target() != null && recentlyBlocked(hit.thrower())) {
      hits.expect(hit);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    BrickbatHits.Throw hit = hits.landing(e);
    if (hit != null && getActiveLevel(hit.thrower()) > 0) {
      fire(hit.thrower(), hit.target(), hit.impact(), false, e);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    hits.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    int spent = stacks.getOrDefault(player.uuid(), 0);
    if (e == null || !recentlyBlocked(player) || spent <= 0) {
      return Outcome.MISSED;
    }
    blockedAt.remove(player.uuid());
    stacks.remove(player.uuid());
    e.setDamage(e.damage() + (spent * byLevel(getConfig().damagePerStackByLevel, use.level())));
    EntityRef target = e.entity();
    Vec3 away = target.location().position().subtract(player.location().position()).withY(0D);
    if (away.lengthSquared() > 1.0E-4D) {
      target.setVelocity(target.velocity().add(away.normalize().multiply(getConfig().knockback))
          .add(0D, getConfig().knockback * 0.4D, 0D));
    }
    fx(target.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .ring(Particles.CRIT, 0.6D, Math.min(12, 3 + spent), 0D)
        .sound(Sounds.ITEM_SHIELD_BLOCK, 0.7F, 1.4F);
    return Outcome.INSTANT;
  }

  private boolean recentlyBlocked(PlayerRef player) {
    Long at = blockedAt.get(player.uuid());
    return at != null && System.currentTimeMillis() - at <= getConfig().windowMillis;
  }

  @ConfigDescription("A Brickbat throw soon after shield blocks spends the guard stacks they built for damage and knockback.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage each spent Counter Guard stack adds at levels 1, 2 and 3.", impact = "Higher values make the returned brick hit harder.")
    double[] damagePerStackByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "How long after a block the next throw spends the stacks, and how long stacks last between blocks, in milliseconds.", impact = "Higher values leave more time to throw.")
    long windowMillis = 3_000L;
    @ConfigDoc(value = "Most guard stacks blocked hits build.", impact = "Higher values let longer blocking pay off more.")
    int maxStacks = 5;
    @ConfigDoc(value = "Knockback speed the returned brick adds, in blocks per tick.", impact = "Higher values shove the target farther.")
    double knockback = 0.6D;
  }
}
