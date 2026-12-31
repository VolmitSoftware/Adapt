package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Enchanting, third ability: a spear hit at a run borrows the Density and Breach of the first mace
 * in the hotbar, counting your speed in blocks per second as blocks fallen. Against players only half the Density
 * applies and Breach is not borrowed.
 */
public final class BorrowedWeight extends PairAbility<BorrowedWeight.Config> {
  static final Id CUE = Id.adapt("kinetics/borrowed_weight");
  private static final Id SMASH_GROUND = Id.minecraft("item.mace.smash_ground");
  private static final int HOTBAR = 9;
  private static final double TICKS_PER_SECOND = 20D;
  private final Map<UUID, KineticsKit.Run> runs = playerState();

  /** The spear hit, the mace lent to it and the speed of the run in blocks per tick. */
  private record Hit(EntityDamageByEntityEvent event, ItemRef mace, double speed) {
  }

  public BorrowedWeight(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("heavy_core"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().speedCap, 0), 2);
    statLore(v, Format.f(getConfig().minSpeed * TICKS_PER_SECOND, 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      KineticsKit.track(runs, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing() || e.damage() <= 0D) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null) {
      return;
    }
    PlayerRef p = combat.attacker();
    double speed = KineticsKit.speed(runs, p);
    ItemRef mace = speed >= getConfig().minSpeed ? lentMace(p) : null;
    if (mace != null) {
      fire(p, combat.target(), combat.target().location(), false, new Hit(e, mace, speed));
    }
  }

  /** The first mace in the hotbar that holds Density or Breach. */
  private static ItemRef lentMace(PlayerRef p) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef stack = p.inventory().item(slot);
      if (stack != null && !stack.isEmpty() && ItemKinds.isMace(stack)
          && (stack.enchantmentLevel(EnchantBoost.DENSITY) > 0 || stack.enchantmentLevel(EnchantBoost.BREACH) > 0)) {
        return stack;
      }
    }
    return null;
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    LivingRef target = use.target();
    if (hit == null || target == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    boolean player = target instanceof PlayerRef;
    double share = byLevel(c.shareByLevel, use.level());
    double blocks = Math.min(hit.speed() * TICKS_PER_SECOND, c.speedCap);
    int density = hit.mace().enchantmentLevel(EnchantBoost.DENSITY);
    int breach = player ? 0 : hit.mace().enchantmentLevel(EnchantBoost.BREACH);
    double extra = EnchantBoost.densityBonus(density, blocks) * share * (player ? c.playerDensityShare : 1D);
    double pierce = EnchantBoost.breachShare(breach) * share;
    if (extra <= 0D && pierce <= 0D) {
      return Outcome.MISSED;
    }
    EntityDamageByEntityEvent e = hit.event();
    e.setDamage(e.damage() + extra);
    CombatMath.pierce(e, pierce);
    addStat(use.player(), "kinetics.borrowed_weight.hits", 1);
    Vec3 heading = target.location().position().subtract(use.player().location().position()).withY(0D);
    double reach = target.width();
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(CUE, KineticsKit.args(this)
            .vector("direction", heading.lengthSquared() < 1.0E-6D ? Vec3.ZERO : heading.normalize())
            .number("blocks", blocks).number("width", reach).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fx) -> fx.dustRing(SkillMaterial.KINETICS_AIR, reach + 0.6D, 16, 0.8F)
            .particle(Particles.dust(SkillMaterial.KINETICS_IMPACT, 0.8F), 6, 0D, 0D, 0D, reach * 0.5D, 0.1D)
            .sound(SMASH_GROUND, 0.7F, 1.4F));
    return Outcome.QUIET;
  }

  @ConfigDescription("A spear hit at a run borrows the Density and Breach of the first mace in your hotbar, counting your speed as the fall.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the mace's Density and Breach the spear borrows at levels 1, 2 and 3.", impact = "Higher values make the run hit closer to a full smash.")
    double[] shareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Most blocks per second of speed that count as blocks fallen.", impact = "Higher values let faster runs hit harder.")
    double speedCap = 10D;
    @ConfigDoc(value = "Slowest speed that counts, in blocks per tick; a sprint clears it, a walk does not.", impact = "Higher values need a faster run.")
    double minSpeed = 0.25D;
    @ConfigDoc(value = "Share of the borrowed Density players take.", impact = "Higher values make the borrowed weight hit players harder.")
    double playerDensityShare = 0.5D;
  }
}
