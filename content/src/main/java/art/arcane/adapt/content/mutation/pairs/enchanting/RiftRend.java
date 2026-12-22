package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Rift, first ability: a Knockback melee hit or a Punch arrow blinks the mob high into open air, and
 * it falls. From level 2 it reappears above the nearest other hostile mob and both take the landing; at level 3 the
 * landing also crushes what stands beside it.
 */
public final class RiftRend extends PairAbility<RiftRend.Config> {
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id PUNCH = Id.minecraft("punch");
  private static final Id FALL = Id.minecraft("fall");
  private static final DataKey<Integer> PUNCH_LEVEL = DataKey.adapt("rift-rend-punch", DataCodecs.INT);

  private final Map<UUID, Long> liftedAt = new ConcurrentHashMap<>();
  private final Map<UUID, Lift> lifts = new ConcurrentHashMap<>();

  public RiftRend(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().liftByLevel, level), 0), 1);
    statLore(v, onOff(level >= getConfig().nearestAtLevel), 2);
    statLore(v, onOff(level >= getConfig().crushAtLevel), 3);
  }

  /** The bow's Punch rides on the arrow, since the hit no longer knows the bow. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    int punch = e.bow().enchantmentLevel(PUNCH);
    if (!e.isCancelled() && punch > 0 && e.shooter() instanceof PlayerRef && e.projectile() != null) {
      e.projectile().data().set(PUNCH_LEVEL, punch);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof MobRef mob) || AbilityDamage.fixed(e) || AbilityDamage.dealing()) {
      return;
    }
    PlayerRef player = null;
    int enchant = 0;
    if (e.damager() instanceof PlayerRef melee && e.cause() == DamageCause.ENTITY_ATTACK) {
      player = melee;
      enchant = melee.inventory().mainHand().enchantmentLevel(KNOCKBACK);
    } else if (e.damager() instanceof ProjectileRef arrow && arrow.shooter() instanceof PlayerRef shooter) {
      Integer punch = arrow.data().get(PUNCH_LEVEL);
      player = shooter;
      enchant = punch == null ? 0 : punch;
    }
    if (player == null || enchant <= 0 || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, mob, mob.location(), false, new Hit(mob, enchant));
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    PlayerRef player = use.player();
    if (hit == null || !liftable(player, hit.mob())) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double lift = byLevel(getConfig().liftByLevel, level) + getConfig().perEnchantLevel * hit.enchant();
    Arrival arrival = arrival(player, hit.mob(), level, lift);
    if (arrival == null) {
      return Outcome.MISSED;
    }
    Loc from = hit.mob().location();
    if (!SafeTeleport.moveEntity(this, player, hit.mob(), arrival.to())) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().millis();
    trim(now);
    liftedAt.put(hit.mob().uuid(), now);
    lifts.put(hit.mob().uuid(), new Lift(player.uuid(), level, arrival.other(), now + getConfig().landingWindowMillis));
    blinkFx(player, from, arrival.to(), lift);
    return Outcome.QUIET;
  }

  private boolean liftable(PlayerRef player, MobRef mob) {
    Long last = liftedAt.get(mob.uuid());
    return !(last != null && AdaptApi.clock().millis() - last < getConfig().gapMillis)
        && !getConfig().bosses.contains(mob.type().toString()) && !getConfig().fallImmune.contains(mob.type().toString())
        && !TargetRules.isBoss(mob) && TargetRules.harmable(this, player, mob);
  }

  private @Nullable Arrival arrival(PlayerRef player, MobRef mob, int level, double lift) {
    if (level >= getConfig().nearestAtLevel) {
      LivingRef other = nearestHostile(player, mob);
      if (other != null) {
        Loc above = other.location().add(0D, lift, 0D);
        if (SafeTeleport.admits(this, player, mob, above)) {
          return new Arrival(above, other.uuid());
        }
      }
    }
    Loc above = mob.location().add(0D, lift, 0D);
    return SafeTeleport.admits(this, player, mob, above) ? new Arrival(above, null) : null;
  }

  private @Nullable LivingRef nearestHostile(PlayerRef player, MobRef mob) {
    Loc at = mob.location();
    double reach = getConfig().nearestRadius;
    LivingRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (EntityRef near : at.world().nearbyEntities(at.position(), reach, reach, reach)) {
      if (!(near instanceof LivingRef other) || other.uuid().equals(mob.uuid()) || !WitchsShelf.hostile(other)
          || TargetRules.isBoss(other) || !TargetRules.harmable(this, player, other)) {
        continue;
      }
      double distance = other.location().distanceSquared(at);
      if (distance <= reach * reach && distance < bestDistance) {
        best = other;
        bestDistance = distance;
      }
    }
    return best;
  }

  /** The lifted mob's fall is the landing: the fall damage is dealt in the player's name, then the level's crush follows. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || e.isCancelled() || !(e.entity() instanceof MobRef mob)) {
      return;
    }
    Lift lift = lifts.remove(mob.uuid());
    PlayerRef player = lift == null ? null : AdaptApi.platform().host().player(lift.player());
    if (lift == null || player == null || !player.isOnline() || AdaptApi.clock().millis() > lift.expires()
        || getActiveLevel(player) <= 0 || Mutations.farmed(player, mob) || !(e.damage() > 0D)) {
      return;
    }
    double landing = e.damage();
    e.setCancelled(true);
    Loc down = mob.location();
    AbilityDamage.dealAs(mob, landing, FALL, player);
    Set<UUID> struck = new HashSet<>();
    struck.add(mob.uuid());
    if (lift.other() != null && AdaptApi.platform().host().entity(lift.other()) instanceof LivingRef other
        && other.isValid() && !other.isDead() && other.location().sameWorld(down)
        && other.location().distance(down) <= getConfig().landOnRadius && landOn(player, other, landing)) {
      struck.add(other.uuid());
    }
    if (lift.level() >= getConfig().crushAtLevel) {
      crush(player, mob, down, landing * getConfig().crushShare, struck);
    }
    landingFx(player, down, lift.level() >= getConfig().crushAtLevel);
  }

  private boolean landOn(PlayerRef player, LivingRef other, double landing) {
    if (Mutations.farmed(player, other) || !TargetRules.harmable(this, player, other)) {
      return false;
    }
    AbilityDamage.dealAs(other, landing, FALL, player);
    return true;
  }

  private void crush(PlayerRef player, MobRef landed, Loc down, double damage, Set<UUID> struck) {
    double r = getConfig().crushRadius;
    for (EntityRef near : down.world().nearbyEntities(down.position(), r, r, r)) {
      if (!(near instanceof MobRef beside) || struck.contains(beside.uuid()) || !beside.isValid() || beside.isDead()
          || beside.location().distance(down) > r || Mutations.farmed(player, beside)
          || !TargetRules.harmable(this, player, beside)) {
        continue;
      }
      struck.add(beside.uuid());
      Vec3 motion = beside.velocity();
      beside.setVelocity(new Vec3(motion.x(), Math.min(motion.y(), -getConfig().crushPush), motion.z()));
      AbilityDamage.dealAs(beside, damage, FALL, player);
    }
  }

  private void trim(long now) {
    if (liftedAt.size() > getConfig().maxTracked) {
      liftedAt.values().removeIf((Long at) -> now - at > getConfig().gapMillis);
    }
    if (lifts.size() > getConfig().maxTracked) {
      lifts.values().removeIf((Lift lift) -> now > lift.expires());
    }
  }

  private void blinkFx(PlayerRef player, Loc from, Loc to, double lift) {
    EnchantingCues.play(this, from.add(0D, 0.5D, 0D), EnchantingDeclarations.CUE_RIFT_REND,
        FxArgs.builder().vector("to", to.position()).number("lift", lift).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.particle(Particles.PORTAL, 14, 0D, 0.5D, 0D, 0.4D, 0.4D)
            .line(Particles.REVERSE_PORTAL, to.x() - from.x(), to.y() - from.y() - 0.5D, to.z() - from.z(), 12)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 1.6F));
  }

  private void landingFx(PlayerRef player, Loc down, boolean crush) {
    EnchantingCues.play(this, down, EnchantingDeclarations.CUE_RIFT_REND_LAND,
        FxArgs.builder().number("radius", crush ? getConfig().crushRadius : 0D).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.particle(Particles.CAMPFIRE_COSY_SMOKE, 4, 0D, 0.1D, 0D, 0.3D, 0.02D)
            .sound(Id.minecraft("entity.generic.big_fall"), 0.7F, 0.9F));
  }

  private record Hit(MobRef mob, int enchant) {
  }

  private record Arrival(Loc to, @Nullable UUID other) {
  }

  private record Lift(UUID player, int level, @Nullable UUID other, long expires) {
  }

  @Override
  public void unregister() {
    liftedAt.clear();
    lifts.clear();
    super.unregister();
  }

  @ConfigDescription("A Knockback hit or Punch arrow blinks a mob high into the air to fall; higher levels drop it on other mobs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks straight up a hit mob is blinked at levels 1, 2 and 3, before the enchantment bonus.", impact = "Higher values drop mobs from higher, for more fall damage.")
    double[] liftByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Blocks added to the lift for each Knockback or Punch level.", impact = "Higher values reward stronger enchantments.")
    double perEnchantLevel = 2D;
    @ConfigDoc(value = "Lowest level at which the mob reappears above the nearest other hostile mob.", impact = "Lower values bring the landing hit earlier.")
    int nearestAtLevel = 2;
    @ConfigDoc(value = "Blocks around the hit mob searched for another hostile mob to land on.", impact = "Higher values find targets farther away.")
    double nearestRadius = 6D;
    @ConfigDoc(value = "Blocks from the other mob the lifted mob may land and still crush it.", impact = "Higher values forgive drifting landings.")
    double landOnRadius = 2.5D;
    @ConfigDoc(value = "Lowest level at which the landing also knocks down and hurts mobs beside it.", impact = "Lower values bring the crush earlier.")
    int crushAtLevel = 3;
    @ConfigDoc(value = "Blocks around the landing spot that the crush reaches.", impact = "Higher values crush wider.")
    double crushRadius = 2D;
    @ConfigDoc(value = "Share of the landing damage mobs beside the landing take.", impact = "Higher values hurt crowds more.")
    double crushShare = 0.5D;
    @ConfigDoc(value = "Downward speed the crush gives mobs beside the landing, in blocks per tick.", impact = "Higher values slam them harder.")
    double crushPush = 0.8D;
    @ConfigDoc(value = "Milliseconds before the same mob can be lifted again.", impact = "Lower values let one mob be lifted more often.")
    long gapMillis = 3000L;
    @ConfigDoc(value = "Milliseconds a lifted mob's fall still counts as the landing.", impact = "Higher values cover taller drops.")
    long landingWindowMillis = 15_000L;
    @ConfigDoc(value = "Creature types never lifted.", impact = "Removing a type lets it be lifted.")
    List<String> bosses = List.of("minecraft:ender_dragon", "minecraft:wither", "minecraft:warden", "minecraft:elder_guardian");
    @ConfigDoc(value = "Creature types that take no fall damage and so are not lifted.", impact = "Removing a type lifts it for nothing.")
    List<String> fallImmune = List.of("minecraft:blaze", "minecraft:ghast", "minecraft:phantom", "minecraft:bat",
        "minecraft:vex", "minecraft:allay", "minecraft:bee", "minecraft:parrot", "minecraft:chicken");
    @ConfigDoc(value = "Most lifted mobs and recent lifts remembered before the oldest are dropped.", impact = "Higher values remember more mobs.")
    int maxTracked = 1024;
  }
}
