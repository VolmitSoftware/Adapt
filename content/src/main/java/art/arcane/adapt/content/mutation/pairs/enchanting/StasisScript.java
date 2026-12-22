package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Chronos, first ability: a Frozen Moment field thrown with an enchanted weapon in hand or on the
 * hotbar becomes a rune circle. Hostile mobs held in it take the weapon's best damage enchantment every second, burn
 * with its Fire Aspect, and are thrown out by its Knockback when the field ends. Players in the field are untouched.
 */
public final class StasisScript extends PairAbility<StasisScript.Config> {
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id TABLE_USE = Id.minecraft("block.enchantment_table.use");
  private static final Id RESONATE = Id.minecraft("block.amethyst_block.resonate");
  private static final int HOTBAR = 9;
  /** Ground friction leaves a horizontal push of about 2.2 times its speed in blocks. */
  private static final double VELOCITY_PER_BLOCK = 0.45D;
  private static final double KNOCK_LIFT = 0.25D;
  private static final double FLOOR_THICKNESS = 0.05D;

  private final Map<UUID, Field> fields = new ConcurrentHashMap<>();

  public StasisScript(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_cluster"));
    requires(FrozenMoment.ID);
    FrozenMoment.listen(getId(), new FrozenMoment.FieldListener() {
      @Override
      public void opened(PlayerRef owner, int level, Loc center, double radius, int ticks) {
        if (isEnabled() && getActiveLevel(owner) > 0) {
          Map<Id, Integer> weapon = weapon(owner);
          if (weapon != null) {
            fire(owner, null, center, false, new Opened(center, radius, ticks, weapon));
          }
        }
      }

      @Override
      public void tick(PlayerRef owner, Loc center, double radius, List<LivingRef> inside) {
        Field field = fields.get(owner.uuid());
        if (field != null && field.center.sameWorld(center) && field.center.distanceSquared(center) < 1.0E-6D) {
          pulse(field, inside);
        }
      }

      @Override
      public void closed(PlayerRef owner) {
        Field field = fields.remove(owner.uuid());
        if (field != null) {
          release(field);
        }
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().perLevelDpsByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().knockPerLevel, 1), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    Opened opened = context(Opened.class);
    if (opened == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    fields.put(owner.uuid(), new Field(owner, opened.center(), use.level(), opened.weapon()));
    EnchantingCues.play(this, opened.center(), EnchantingDeclarations.CUE_STASIS_SCRIPT, FxArgs.builder()
            .number("radius", opened.radius()).integer("ticks", opened.ticks()).build(), FxPriority.COMBAT, owner,
        (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 12, 0D, 0.2D, 0D, opened.radius() * 0.6D, 0.02D)
            .sound(TABLE_USE, 0.4F, 0.9F));
    double across = opened.radius() * 2D;
    EnchantingPairKit.packMark(this, opened.center(), owner, PackLook.RUNE_RING, SkillMaterial.ENCHANTING_INK,
        new Vec3(across, FLOOR_THICKNESS, across), Quat.IDENTITY, opened.ticks());
    return Outcome.QUIET;
  }

  /** The first-listed enchanted melee weapon: the main hand, else the hotbar weapon with the highest damage enchantment. */
  @Nullable Map<Id, Integer> weapon(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    ItemRef held = inventory.mainHand();
    if (scripted(held)) {
      return Map.copyOf(held.enchantments());
    }
    ItemRef best = null;
    int bestLevel = 0;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = inventory.item(slot);
      if (scripted(item)) {
        int level = Math.max(1, damageLevel(item.enchantments(), null));
        if (level > bestLevel) {
          best = item;
          bestLevel = level;
        }
      }
    }
    return best == null ? null : Map.copyOf(best.enchantments());
  }

  private static boolean scripted(@Nullable ItemRef item) {
    if (item == null || item.isEmpty() || !QuickenedEdge.meleeWeapon(item)) {
      return false;
    }
    Map<Id, Integer> levels = item.enchantments();
    return damageLevel(levels, null) > 0 || levels.getOrDefault(FIRE_ASPECT, 0) > 0
        || levels.getOrDefault(KNOCKBACK, 0) > 0;
  }

  /**
   * The best damage enchantment level that applies to {@code target}: Sharpness on all, Smite on undead, Bane of
   * Arthropods on arthropods. With no target, the highest of the three.
   */
  static int damageLevel(Map<Id, Integer> levels, @Nullable LivingRef target) {
    int best = levels.getOrDefault(EnchantBoost.SHARPNESS, 0);
    for (Id kind : List.of(EnchantBoost.SMITE, EnchantBoost.BANE_OF_ARTHROPODS)) {
      int level = levels.getOrDefault(kind, 0);
      if (level > best && (target == null || EnchantBoost.damageBonus(Map.of(kind, 1), target, null, false) > 0D)) {
        best = level;
      }
    }
    return best;
  }

  private void pulse(Field field, List<LivingRef> inside) {
    PlayerRef owner = field.owner;
    if (!owner.isOnline() || getActiveLevel(owner) <= 0) {
      return;
    }
    Config config = getConfig();
    double perLevel = byLevel(config.perLevelDpsByLevel, field.level);
    int fireAspect = field.weapon.getOrDefault(FIRE_ASPECT, 0);
    List<LivingRef> held = new ArrayList<>();
    boolean voiced = false;
    for (LivingRef living : inside) {
      if (!struck(owner, living)) {
        continue;
      }
      held.add(living);
      double damage = perLevel * damageLevel(field.weapon, living);
      if (damage > 0D) {
        AbilityDamage.deal(living, damage, owner);
      }
      if (fireAspect > 0 && !living.isDead()) {
        living.setFireTicks(Math.max(living.fireTicks(), fireAspect * config.fireTicksPerLevel));
      }
      spark(owner, living, !voiced);
      voiced = true;
    }
    field.members = held;
  }

  private boolean struck(PlayerRef owner, LivingRef living) {
    return !(living instanceof PlayerRef) && living.isValid() && !living.isDead() && living.has(EntityTrait.ENEMY)
        && !living.has(EntityTrait.ARMOR_STAND) && !Minions.isMinion(living) && TargetRules.harmable(this, owner, living);
  }

  private void spark(PlayerRef owner, LivingRef living, boolean voice) {
    EnchantingCues.play(this, living, EnchantingDeclarations.CUE_STASIS_SCRIPT_PULSE,
        FxArgs.builder().flag("voice", voice).build(), FxPriority.COMBAT, owner, (FxEmitter fx) -> {
          fx.particle(Particles.CRIT, 3, 0D, living.height() * 0.5D, 0D, 0.2D, 0.05D);
          if (voice) {
            fx.sound(RESONATE, 0.5F, 1.2F);
          }
        });
  }

  /** Knockback on the weapon throws the mobs still held out of the circle when the field ends. */
  private void release(Field field) {
    int knockback = field.weapon.getOrDefault(KNOCKBACK, 0);
    if (knockback <= 0) {
      return;
    }
    double speed = knockback * getConfig().knockPerLevel * VELOCITY_PER_BLOCK;
    for (LivingRef living : field.members) {
      if (!living.isValid() || living.isDead() || !TargetRules.movable(field.owner, living)) {
        continue;
      }
      Vec3 away = living.location().position().subtract(field.center.position()).withY(0D);
      Vec3 out = away.lengthSquared() < 1.0E-6D ? field.owner.location().direction().withY(0D) : away;
      if (out.lengthSquared() < 1.0E-6D) {
        continue;
      }
      Vec3 push = out.normalize().multiply(speed).add(0D, KNOCK_LIFT, 0D);
      AdaptApi.scheduler().runEntity(living, () -> living.setVelocity(push));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    fields.clear();
    super.unregister();
  }

  private record Opened(Loc center, double radius, int ticks, Map<Id, Integer> weapon) {
  }

  private static final class Field {
    private final PlayerRef owner;
    private final Loc center;
    private final int level;
    private final Map<Id, Integer> weapon;
    private volatile List<LivingRef> members = List.of();

    private Field(PlayerRef owner, Loc center, int level, Map<Id, Integer> weapon) {
      this.owner = owner;
      this.center = center;
      this.level = level;
      this.weapon = weapon;
    }
  }

  @ConfigDescription("Mobs held in your Frozen Moment field take your weapon's enchantments every second and are thrown out by its Knockback when it ends.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Damage per second for each level of the weapon's best damage enchantment, at levels 1, 2 and 3.", impact = "Higher values kill held mobs faster.")
    double[] perLevelDpsByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Blocks a held mob is thrown per Knockback level when the field ends.", impact = "Higher values throw them further.")
    double knockPerLevel = 1.0D;
    @ConfigDoc(value = "Burning kept on held mobs per Fire Aspect level, in ticks.", impact = "Higher values keep them burning longer after the field.")
    int fireTicksPerLevel = 80;
  }
}
