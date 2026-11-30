package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Axes leading Enchanting, first ability: an axe thrown with an enchanted book in the off hand carries the book's
 * weapon enchantments to what it hits. The book is kept; the ability's cooldown is the book's rest.
 */
public final class BorrowedEdge extends PairAbility<BorrowedEdge.Config> {
  private static final Id BOOK = Id.minecraft("enchanted_book");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id SMITE = Id.minecraft("smite");
  private static final Id BANE = Id.minecraft("bane_of_arthropods");
  private static final Id LOOTING = Id.minecraft("looting");
  private static final List<Id> WEAPON = List.of(FIRE_ASPECT, KNOCKBACK, SHARPNESS, SMITE, BANE, LOOTING);
  private static final Set<Id> ARTHROPODS = Set.of(Id.minecraft("spider"), Id.minecraft("cave_spider"), Id.minecraft("bee"),
      Id.minecraft("silverfish"), Id.minecraft("endermite"));
  private final Map<UUID, Map<Id, Integer>> carried = new ConcurrentHashMap<>();
  private final Map<UUID, Integer> looted = new ConcurrentHashMap<>();

  public BorrowedEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().enchantmentsByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    ItemRef off = player.inventory().offHand();
    if (off == null || !BOOK.equals(off.type()) || getActiveLevel(player) <= 0) {
      return;
    }
    ProjectileRef ball = AxesKit.justThrown(player);
    if (ball != null && !carried.containsKey(ball.uuid())) {
      fire(player, null, ball.location(), false, ball);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileRef ball = context(ProjectileRef.class);
    ItemRef book = use.player().inventory().offHand();
    if (ball == null || book == null || !BOOK.equals(book.type())) {
      return Outcome.MISSED;
    }
    Map<Id, Integer> taken = new LinkedHashMap<>();
    int room = byLevel(getConfig().enchantmentsByLevel, use.level());
    for (Id enchantment : WEAPON) {
      int level = book.storedEnchantments().getOrDefault(enchantment, 0);
      if (level > 0 && taken.size() < room) {
        taken.put(enchantment, level);
      }
    }
    if (taken.isEmpty() || carried.size() >= getConfig().maxTracked) {
      return Outcome.MISSED;
    }
    carried.put(ball.uuid(), taken);
    fx(ball.location(), FxPriority.TRAIL, FxKind.AESTHETIC, use.player()).burst(Particles.ENCHANT, 10, 0.3D);
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    Map<Id, Integer> edge = carried.remove(e.projectile().uuid());
    PlayerRef player = AxesKit.thrower(e.projectile());
    if (edge == null || player == null || !(e.hitEntity() instanceof LivingRef target) || !canDamageTarget(player, target)) {
      return;
    }
    strike(player, target, e.projectile().location().position(), edge);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Integer looting = looted.remove(e.entity().uuid());
    if (looting == null) {
      return;
    }
    for (ItemRef drop : e.drops()) {
      if (drop != null && !drop.isEmpty() && drop.maxStackSize() > 1) {
        drop.setAmount(Math.min(drop.maxStackSize(), drop.amount() + ThreadLocalRandom.current().nextInt(looting + 1)));
      }
    }
  }

  private void strike(PlayerRef player, LivingRef target, Vec3 from, Map<Id, Integer> edge) {
    double bonus = 0D;
    int sharpness = edge.getOrDefault(SHARPNESS, 0);
    if (sharpness > 0) {
      bonus += 0.5D * sharpness + 0.5D;
    }
    if (target.has(EntityTrait.UNDEAD)) {
      bonus += 2.5D * edge.getOrDefault(SMITE, 0);
    }
    if (ARTHROPODS.contains(target.type())) {
      bonus += 2.5D * edge.getOrDefault(BANE, 0);
    }
    int fire = edge.getOrDefault(FIRE_ASPECT, 0);
    if (fire > 0) {
      target.setFireTicks(Math.max(target.fireTicks(), fire * 80));
    }
    int knockback = edge.getOrDefault(KNOCKBACK, 0);
    if (knockback > 0) {
      Vec3 away = target.location().position().subtract(from);
      Vec3 flat = new Vec3(away.x(), 0D, away.z());
      if (flat.lengthSquared() > 1.0E-6D) {
        target.setVelocity(target.velocity().add(flat.normalize().multiply(0.5D * knockback)).add(0D, 0.1D, 0D));
      }
    }
    int looting = edge.getOrDefault(LOOTING, 0);
    if (looting > 0 && looted.size() < getConfig().maxTracked) {
      looted.put(target.uuid(), looting);
    }
    if (bonus > 0D) {
      double damage = bonus;
      AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, damage, player));
    }
  }

  @Override
  public void unregister() {
    carried.clear();
    looted.clear();
    super.unregister();
  }

  @ConfigDescription("An axe thrown with an enchanted book in the off hand carries the book's weapon enchantments.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Weapon enchantments a throw carries at levels 1, 2 and 3.", impact = "Higher values carry more of the book.")
    int[] enchantmentsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most throws and struck mobs remembered at once.", impact = "Lower values bound memory on busy servers.")
    int maxTracked = 512;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
