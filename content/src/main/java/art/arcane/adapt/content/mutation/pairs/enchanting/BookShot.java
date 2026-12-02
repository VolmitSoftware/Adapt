package art.arcane.adapt.content.mutation.pairs.enchanting;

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
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Ranged, first ability: the enchanted book in your off hand lends its enchantments to your shots,
 * Sharpness as Power, Fire Aspect as Flame, Knockback as Punch, and Looting as extra drops.
 */
public final class BookShot extends PairAbility<BookShot.Config> {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id LOOTING = Id.minecraft("looting");
  private static final List<Id> LENDABLE = List.of(SHARPNESS, FIRE_ASPECT, KNOCKBACK, LOOTING);
  private static final DataKey<String> LENT = DataKey.adapt("enchanting-book-shot", DataCodecs.STRING);

  public BookShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().lentByLevel, level), 1);
    statLore(v, byLevel(getConfig().levelCapByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef shot)
        || !ShotFilter.launcher(getConfig().launchers, e.bow()) || !ShotFilter.projectile(getConfig().projectiles, shot)
        || getActiveLevel(player) <= 0
        || EnchantingPairKit.bookHand(player, false, true) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent e = context(EntityShootBowEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    Map<Id, Integer> stored = use.player().inventory().offHand().storedEnchantments();
    Map<Id, Integer> lent = new LinkedHashMap<>();
    int room = byLevel(getConfig().lentByLevel, use.level());
    int cap = byLevel(getConfig().levelCapByLevel, use.level());
    for (Id enchant : LENDABLE) {
      Integer level = stored.get(enchant);
      if (level != null && level > 0 && lent.size() < room) {
        lent.put(enchant, Math.min(cap, level));
      }
    }
    if (lent.isEmpty()) {
      return Outcome.MISSED;
    }
    e.projectile().data().set(LENT, EnchantingPairKit.writeLevels(lent));
    FxAttach trail = Fx.attach(this, e.projectile(), new FxCue(EnchantingDeclarations.CUE_GLYPH_TRAIL,
        FxArgs.builder().color("tint", lentColor(lent.keySet().iterator().next())).build()), FxKind.AESTHETIC, use.player());
    if (!trail.active()) {
      fx(use.player().eyeLocation(), FxPriority.AMBIENT, FxKind.AESTHETIC, use.player())
          .particle(Particles.ENCHANT, 4, 0, 0, 0, 0.3D, 0.03D);
    }
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Map<Id, Integer> lent = lent(e.damager());
    if (lent.isEmpty()) {
      return;
    }
    int power = lent.getOrDefault(SHARPNESS, 0);
    if (power > 0) {
      e.setDamage(e.damage() * (1D + (getConfig().powerPerLevel * (power + 1))));
    }
    EntityRef victim = e.entity();
    int flame = lent.getOrDefault(FIRE_ASPECT, 0);
    if (flame > 0) {
      victim.setFireTicks(Math.max(victim.fireTicks(), getConfig().flameTicks));
    }
    int punch = lent.getOrDefault(KNOCKBACK, 0);
    if (punch > 0) {
      Vec3 away = victim.location().position().subtract(e.damager().location().position()).withY(0D);
      if (away.lengthSquared() > 1.0E-6D) {
        victim.setVelocity(away.normalize().multiply(getConfig().punchPerLevel * punch).withY(0.1D));
      }
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    int looting = lent(e.directDamager()).getOrDefault(LOOTING, 0);
    List<ItemRef> drops = e.drops();
    if (looting <= 0 || drops.isEmpty() || e.entity() instanceof PlayerRef) {
      return;
    }
    for (int i = 0; i < looting; i++) {
      if (ThreadLocalRandom.current().nextDouble() < getConfig().lootingChance) {
        ItemRef extra = drops.get(ThreadLocalRandom.current().nextInt(drops.size())).copy();
        extra.setAmount(1);
        drops.add(extra);
      }
    }
  }

  /** The trail colour of the enchantment a shot borrows: red power, orange flame, white punch, green looting. */
  private static Rgb lentColor(Id enchant) {
    if (FIRE_ASPECT.equals(enchant)) {
      return Rgb.of(0xFF8A2A);
    }
    if (KNOCKBACK.equals(enchant)) {
      return Rgb.of(0xF0F0FF);
    }
    if (LOOTING.equals(enchant)) {
      return Rgb.of(0x5FE36A);
    }
    return Rgb.of(0xE0404A);
  }

  private static Map<Id, Integer> lent(EntityRef damager) {
    return damager instanceof ProjectileRef projectile ? EnchantingPairKit.readLevels(projectile.data().get(LENT)) : Map.of();
  }

  @ConfigDescription("The enchanted book in your off hand lends its weapon enchantments to your bow shots.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Enchantments the book lends at levels 1, 2 and 3.", impact = "Higher values lend more of the book.")
    int[] lentByLevel = {1, 2, 3};
    @ConfigDoc(value = "Highest level a lent enchantment works at, at levels 1, 2 and 3.", impact = "Higher values lend stronger enchantments.")
    int[] levelCapByLevel = {1, 2, 10};
    @ConfigDoc(value = "Damage share each lent Power level adds, as vanilla Power counts it.", impact = "Higher values make lent Sharpness hit harder.")
    double powerPerLevel = 0.25D;
    @ConfigDoc(value = "Ticks a lent Flame sets the target burning.", impact = "Higher values burn longer.")
    int flameTicks = 100;
    @ConfigDoc(value = "Knockback speed each lent Punch level adds.", impact = "Higher values push targets farther.")
    double punchPerLevel = 0.5D;
    @ConfigDoc(value = "Chance each lent Looting level adds one more drop.", impact = "Higher values give more drops.")
    double lootingChance = 0.5D;
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.ANY);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ANY);
  }
}
