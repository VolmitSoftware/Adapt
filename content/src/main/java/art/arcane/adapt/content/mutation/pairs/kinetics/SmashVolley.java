package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Quiver;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Kinetics leading Ranged, first ability: a landed mace smash looses arrows from the inventory out of the crater, one
 * at each of the nearest foes, carrying the best hotbar bow's Power, Flame and Punch.
 */
public final class SmashVolley extends PairAbility<SmashVolley.Config> {
  static final Id CUE = Id.adapt("kinetics/smash_volley");
  private static final Id BOW = Id.minecraft("bow");
  private static final Id TIPPED = Id.minecraft("tipped_arrow");
  private static final Set<Id> AMMO = Set.of(RangedProjectiles.ARROW, TIPPED, RangedProjectiles.SPECTRAL_ARROW);
  private static final Id POWER = Id.minecraft("power");
  private static final Id FLAME = Id.minecraft("flame");
  private static final Id PUNCH = Id.minecraft("punch");
  private static final int HOTBAR = 9;
  private static final double ARROW_GRAVITY = 0.05D;
  private static final ProjectileMemo<Integer> PUNCHED = ProjectileMemo.create();
  private static final ProjectileMemo<UUID> SPARED = ProjectileMemo.create();

  public SmashVolley(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("heavy_core"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().arrowsByLevel, level), 1);
    statLore(v, Format.f(getConfig().range, 0), 2);
    statLore(v, onOff(true), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), e.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef smashed = use.target();
    Loc crater = use.center();
    Config c = getConfig();
    List<LivingRef> foes = new ArrayList<>(KineticsKit.foes(this, p, crater, c.range, KineticsKit.MAX_CREATURES));
    if (smashed != null) {
      foes.removeIf((LivingRef foe) -> foe.uuid().equals(smashed.uuid()));
    }
    int wanted = Math.min(byLevel(c.arrowsByLevel, use.level()), foes.size());
    ItemRef bow = bestBow(p);
    Loc from = crater.add(0D, c.rise, 0D);
    int fired = 0;
    for (int i = 0; i < wanted; i++) {
      ItemRef ammo = takeArrow(p);
      if (ammo == null) {
        break;
      }
      if (loose(p, ammo, bow, from, foes.get(i), smashed)) {
        fired++;
      }
    }
    if (fired <= 0) {
      return Outcome.MISSED;
    }
    int volley = fired;
    addStat(p, "kinetics.smash-volley.arrows", volley);
    cue(crater, new FxCue(CUE, KineticsKit.args(this).integer("arrows", volley).number("rise", c.rise).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 4 + volley, 0D, c.rise, 0D, 0.4D, 0.1D)
            .sound(Sounds.ENTITY_ARROW_SHOOT, 0.8F, 0.9F));
    return Outcome.QUIET;
  }

  private boolean loose(PlayerRef p, ItemRef ammo, @Nullable ItemRef bow, Loc from, LivingRef foe, @Nullable LivingRef smashed) {
    Config c = getConfig();
    Vec3 to = foe.location().add(0D, foe.height() * 0.5D, 0D).position().subtract(from.position());
    double distance = to.length();
    if (distance < 1.0E-3D) {
      return false;
    }
    double flight = distance / c.speed;
    Vec3 velocity = to.multiply(1D / flight).add(0D, 0.5D * ARROW_GRAVITY * flight, 0D);
    int power = level(bow, POWER);
    int punch = level(bow, PUNCH);
    boolean flame = level(bow, FLAME) > 0;
    Id type = RangedProjectiles.SPECTRAL_ARROW.equals(ammo.type()) ? RangedProjectiles.SPECTRAL_ARROW : RangedProjectiles.ARROW;
    ProjectileRef arrow = p.launchProjectile(type, (ProjectileRef launched) -> {
      launched.setVelocity(velocity);
      launched.setCritical(true);
      launched.setDamage(c.damage + (power > 0 ? (power * c.powerPerLevel) + c.powerPerLevel : 0D));
      launched.setPickupRule(ArrowPickup.ALLOWED);
      launched.setPickupItem(ammo);
      if (TIPPED.equals(ammo.type())) {
        launched.setArrowPotion(ammo.potionContents().orElse(PotionContents.EMPTY));
      }
      if (flame) {
        launched.setFireTicks(c.flameTicks);
      }
    });
    if (arrow == null) {
      p.inventory().addItem(ammo);
      return false;
    }
    if (smashed != null) {
      SPARED.set(arrow, smashed.uuid());
    }
    // A teleport clears the arrow's speed on arrival.
    arrow.teleport(from.withRotation(arrow.location().yaw(), arrow.location().pitch()), TeleportCause.PLUGIN)
        .thenAccept((Boolean moved) -> AdaptApi.scheduler().runEntity(arrow, () -> arrow.setVelocity(velocity)));
    if (punch > 0) {
      PUNCHED.set(arrow, punch);
    }
    BoltPort.current().adopt(arrow, BoltSpec.builder(AdaptIds.EntityStyles.BOLT).trail(Id.adapt("fletch")).build())
        .ifPresent((Bolt bolt) -> bolt.home(foe, Math.toDegrees(c.homing)));
    return true;
  }

  /** A smashed creature that survives stands where the arrows start and would throw them back, so they pass it. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(ProjectileHitEvent e) {
    EntityRef hit = e.hitEntity();
    if (hit != null && hit.uuid().equals(SPARED.get(e.projectile()))) {
      e.setCancelled(true);
    }
  }

  /** Punch on a volley arrow: the knockback vanilla gives a bow with Punch, since an arrow carries none of its own. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof ProjectileRef arrow) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Integer punch = PUNCHED.get(arrow);
    if (punch == null || punch <= 0) {
      return;
    }
    PUNCHED.remove(arrow);
    Vec3 flat = arrow.velocity().withY(0D);
    if (flat.lengthSquared() < 1.0E-6D) {
      return;
    }
    target.setVelocity(target.velocity().add(flat.normalize().multiply(punch * getConfig().punchPerLevel))
        .add(0D, getConfig().punchLift, 0D));
  }

  /** The hotbar bow with the most Power, then Punch, then Flame; null when the hotbar has no bow. */
  static @Nullable ItemRef bestBow(PlayerRef p) {
    InventoryRef inventory = p.inventory();
    ItemRef best = null;
    int bestScore = -1;
    for (int slot = 0; slot < Math.min(HOTBAR, inventory.size()); slot++) {
      ItemRef item = inventory.item(slot);
      if (item == null || item.isEmpty() || !BOW.equals(item.type())) {
        continue;
      }
      int score = (level(item, POWER) * 100) + (level(item, PUNCH) * 10) + level(item, FLAME);
      if (score > bestScore) {
        best = item;
        bestScore = score;
      }
    }
    return best;
  }

  /** One arrow taken out of the inventory, then a Quiver; tipped and spectral arrows keep their kind. */
  private static @Nullable ItemRef takeArrow(PlayerRef p) {
    InventoryRef inventory = p.inventory();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef stack = inventory.item(slot);
      if (stack == null || stack.isEmpty() || !AMMO.contains(stack.type())) {
        continue;
      }
      ItemRef one = stack.copyWithAmount(1);
      if (stack.amount() <= 1) {
        inventory.clear(slot);
      } else {
        stack.setAmount(stack.amount() - 1);
        inventory.setItem(slot, stack);
      }
      return one;
    }
    return Quiver.takeArrow(p, (ItemRef unit) -> AMMO.contains(unit.type()));
  }

  private static int level(@Nullable ItemRef item, Id enchantment) {
    return item == null || item.isEmpty() ? 0 : item.enchantmentLevel(enchantment);
  }

  @ConfigDescription("A landed mace smash fires arrows from your inventory at the nearest creatures, carrying your best hotbar bow's enchantments.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Arrows fired from one smash at levels 1, 2 and 3, one per creature.", impact = "Higher values fire bigger volleys.")
    int[] arrowsByLevel = {3, 5, 8};
    @ConfigDoc(value = "How far from the impact a creature may be to draw an arrow, in blocks.", impact = "Higher values reach farther creatures.")
    double range = 16D;
    @ConfigDoc(value = "Radians a volley arrow turns toward its creature each tick, where homing arrows fly.", impact = "Higher values make the arrows harder to dodge.")
    double homing = 0.15D;
    @ConfigDoc(value = "Speed of a volley arrow, in blocks per tick.", impact = "Higher values make the arrows arrive sooner and hit harder.")
    double speed = 2.4D;
    @ConfigDoc(value = "Base damage of a volley arrow before speed, as a bow arrow's.", impact = "Higher values make each arrow hurt more.")
    double damage = 2D;
    @ConfigDoc(value = "Base damage Power adds per level, plus once more for having Power, as vanilla.", impact = "Higher values make Power count for more.")
    double powerPerLevel = 0.5D;
    @ConfigDoc(value = "Ticks a Flame bow's volley arrow burns, and sets alight what it hits.", impact = "Higher values burn longer.")
    int flameTicks = 100;
    @ConfigDoc(value = "Knockback per Punch level, in blocks per tick.", impact = "Higher values throw struck creatures farther.")
    double punchPerLevel = 0.6D;
    @ConfigDoc(value = "Upward push of a Punch hit, in blocks per tick.", impact = "Higher values lift struck creatures more.")
    double punchLift = 0.1D;
    @ConfigDoc(value = "Height above the impact the arrows leave from, in blocks.", impact = "Higher values loose the volley from higher up.")
    double rise = 0.6D;
  }
}
