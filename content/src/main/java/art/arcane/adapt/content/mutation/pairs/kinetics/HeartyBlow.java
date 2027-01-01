package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Herbalism, second ability: a full-strength mace or spear hit spends saturation, then hunger down to
 * a floor, for extra damage, and a landed smash grows its shockwave by the same share.
 */
public final class HeartyBlow extends PairAbility<HeartyBlow.Config> {
  static final Id CUE = Id.adapt("kinetics/hearty_blow");
  private static final Id EAT = Id.minecraft("entity.generic.eat");
  /** Vanilla scales a swing's damage by 0.2 + 0.8 x strength squared. */
  private static final double WEAK_SHARE = 0.2D;
  private final Map<UUID, Swing> swings = playerState();

  public HeartyBlow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bread"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().pointsByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().perPoint, 0), 2);
    statLore(v, Format.f(getConfig().hungerFloor, 0), 3);
  }

  /** The attack strength is read here, before vanilla resets it for the hit. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PrePlayerAttackEntityEvent e) {
    PlayerRef p = e.player();
    if (e.isCancelled() || !e.willAttack() || !(e.attacked() instanceof LivingRef target)
        || !KineticsKit.holdsMaceOrSpear(p) || getActiveLevel(p) <= 0) {
      return;
    }
    swings.put(p.uuid(), new Swing(target.uuid(), AdaptApi.clock().tick(), p.attackStrength(), p.fallDistance()));
  }

  /** Mod loaders score the smash before the hit and Paper after it; either way the bonus is spent once. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    Swing swing = p == null ? null : fresh(p, e.target());
    if (swing == null) {
      return;
    }
    double bonus = resolve(p, e.target(), swing);
    double hit = MaceSmash.damage(swing.fall, e.weapon());
    if (bonus > 0D && hit > 0D) {
      Comet.strengthen(e, p, bonus / hit);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef p)
        || !(e.entity() instanceof LivingRef target) || !KineticsKit.holdsMaceOrSpear(p) || getActiveLevel(p) <= 0) {
      return;
    }
    Swing swing = fresh(p, target);
    if (swing == null) {
      swing = unseen(p, target, e.damage());
    }
    double bonus = resolve(p, target, swing);
    if (bonus > 0D) {
      e.setDamage(e.damage() + bonus);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Swing swing = context(Swing.class);
    LivingRef target = use.target();
    PlayerRef p = use.player();
    if (swing == null || target == null) {
      return Outcome.MISSED;
    }
    boolean player = target instanceof PlayerRef;
    int points = points(p.foodLevel(), p.saturation(), byLevel(getConfig().pointsByLevel, use.level()),
        getConfig().hungerFloor);
    if (player) {
      points = Math.min(points, (int) Math.ceil(getConfig().playerCap / Math.max(0.01D, getConfig().playerPerPoint)));
    }
    // consumeFood refuses a charge that would end exactly on its floor, so it is asked one point lower; points never
    // take the bar below the real floor.
    if (points <= 0 || !HerbalismHungryHippo.drain(p, this, points, getConfig().hungerFloor - 1)) {
      return Outcome.MISSED;
    }
    swing.bonus = player ? Math.min(getConfig().playerCap, points * getConfig().playerPerPoint)
        : points * getConfig().perPoint;
    crumbs(p, target, points);
    return Outcome.QUIET;
  }

  /** Food points a hit may spend: up to {@code most}, and never more than lies above {@code floor}. */
  static int points(int food, double saturation, int most, int floor) {
    double spare = food + Math.max(0D, saturation) - floor;
    return spare < 1D ? 0 : Math.min(most, (int) Math.floor(spare));
  }

  /** The hit's bonus, spending food on the first ask for this swing; 0 for a weak swing. */
  private double resolve(PlayerRef p, LivingRef target, Swing swing) {
    if (!swing.resolved) {
      swing.resolved = true;
      if (swing.strength >= getConfig().strengthGate) {
        fire(p, target, target.location(), false, swing);
      }
    }
    return swing.bonus;
  }

  /** The swing posted for this target this tick or the one before, else null. */
  private @Nullable Swing fresh(PlayerRef p, LivingRef target) {
    Swing swing = swings.get(p.uuid());
    return swing != null && swing.target.equals(target.uuid()) && AdaptApi.clock().tick() - swing.tick <= 1L ? swing : null;
  }

  /**
   * A hit with no pre-attack event: Spigot posts none, and a running spear hit is not a swing. A spear hit counts at
   * full strength; a mace hit's strength is read back from its damage against the player's attack damage.
   */
  private Swing unseen(PlayerRef p, LivingRef target, double damage) {
    float strength = 1F;
    if (ItemKinds.isMace(p.inventory().mainHand()) && p.hasAttribute(Attributes.ATTACK_DAMAGE)) {
      double full = p.attributeValue(Attributes.ATTACK_DAMAGE);
      double share = full > 0D ? Math.max(0D, (damage / full - WEAK_SHARE) / (1D - WEAK_SHARE)) : 1D;
      strength = (float) Math.min(1D, Math.sqrt(share));
    }
    Swing swing = new Swing(target.uuid(), AdaptApi.clock().tick(), strength, p.fallDistance());
    swings.put(p.uuid(), swing);
    return swing;
  }

  /** Crumbs burst from the struck side, more for more food spent, with a crunch under the hit. */
  private void crumbs(PlayerRef p, LivingRef target, int points) {
    Loc contact = FxAnchors.contact(target, p.location());
    cue(contact, new FxCue(CUE, KineticsKit.args(this).integer("points", points).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.dust(SkillMaterial.HERBALISM_POLLEN, 0.6F), points * 2, 0D, 0D, 0D, 0.2D, 0.05D)
            .particle(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.5F), points, 0D, 0D, 0D, 0.15D, 0.05D)
            .particle(Particles.dust(SkillMaterial.KINETICS_IMPACT, 0.7F), 1, 0D, 0D, 0D, 0D, 0D)
            .sound(EAT, 0.6F, 0.7F));
  }

  /** One swing at a creature: when, at what strength and fall, and the bonus it was given once resolved. */
  static final class Swing {
    private final UUID target;
    private final long tick;
    private final float strength;
    private final double fall;
    private boolean resolved;
    private double bonus;

    Swing(UUID target, long tick, float strength, double fall) {
      this.target = target;
      this.tick = tick;
      this.strength = strength;
      this.fall = fall;
    }
  }

  @ConfigDescription("Full-strength mace and spear hits spend saturation, then hunger down to a floor, for extra damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most food points one hit spends at levels 1, 2 and 3.", impact = "Higher values turn more food into each hit.")
    int[] pointsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Damage each food point adds against creatures.", impact = "Higher values make each point hit harder.")
    double perPoint = 2D;
    @ConfigDoc(value = "Damage each food point adds against players.", impact = "Higher values make the bonus count more in duels.")
    double playerPerPoint = 1D;
    @ConfigDoc(value = "Most extra damage one hit deals to a player.", impact = "Higher values let the bonus count more in duels.")
    double playerCap = 3D;
    @ConfigDoc(value = "Hunger the bonus never takes you below, so you can still sprint.", impact = "Higher values keep more of your food bar but leave less to spend.")
    int hungerFloor = 6;
    @ConfigDoc(value = "Attack charge a swing needs, from 0 to 1.", impact = "Higher values ask for a fuller charge before food is spent.")
    double strengthGate = 0.9D;
  }
}
