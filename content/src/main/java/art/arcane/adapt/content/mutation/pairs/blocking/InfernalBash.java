package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;

/**
 * Blocking leading Nether, second ability: every landed shield bash bursts into hellfire around the target. Each
 * creature in the burst takes fire damage and burns, and the bashed target is thrown back further. Fire is damage and
 * burning only; no fire blocks are placed.
 */
public final class InfernalBash extends ShieldAbility<InfernalBash.Config> {
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Id IN_FIRE = Id.minecraft("in_fire");

  public InfernalBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, Format.f(byLevel(c.damageByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(c.burnTicksByLevel, level) * 50D, 0), 2);
    statLore(v, Format.f(c.radius, 0), 3);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    if (canDamageTarget(striker, target)) {
      fire(striker, target, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef striker = use.player();
    LivingRef target = use.target();
    if (target == null || !target.isValid() || target.isDead() || !canDamageTarget(striker, target)) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int level = use.level();
    BlockingBulwarkBash.shove(this, striker, target, c.knockbackBlocks, 0);
    Loc center = target.location();
    for (LivingRef creature : creaturesAround(striker, target, center)) {
      AdaptApi.scheduler().runEntity(creature, () -> burn(striker, creature, level));
    }
    burst(striker, target);
    return Outcome.QUIET;
  }

  private List<LivingRef> creaturesAround(PlayerRef striker, LivingRef target, Loc center) {
    double radius = getConfig().radius;
    List<LivingRef> inside = new ArrayList<>();
    inside.add(target);
    for (EntityRef near : target.nearbyEntities(radius, radius, radius)) {
      if (near instanceof LivingRef creature && !creature.uuid().equals(target.uuid()) && !creature.uuid().equals(striker.uuid())
          && creature.isValid() && !creature.isDead() && creature.location().sameWorld(center)
          && creature.location().distanceSquared(center) <= radius * radius && TargetRules.harmable(this, striker, creature)) {
        inside.add(creature);
      }
    }
    return inside;
  }

  private void burn(PlayerRef striker, LivingRef creature, int level) {
    if (!creature.isValid() || creature.isDead() || creature.fireImmune() || creature.hasEffect(FIRE_RESISTANCE)) {
      return;
    }
    Config c = getConfig();
    boolean player = creature instanceof PlayerRef;
    double damage = byLevel(c.damageByLevel, level) * (player ? c.playerShare : 1D);
    int ticks = player ? c.playerBurnTicks : byLevel(c.burnTicksByLevel, level);
    AbilityDamage.dealAs(creature, damage, IN_FIRE, striker);
    creature.setFireTicks(Math.max(creature.fireTicks(), ticks));
  }

  private void burst(PlayerRef striker, LivingRef target) {
    double radius = getConfig().radius;
    FxArgs ring = FxArgs.builder().integer("phase", 0).number("radius", radius).build();
    GuardFx.cue(this, target.location().add(0, 1D, 0), BlockingDeclarations.CUE_INFERNAL_BASH, ring, FxPriority.COMBAT,
        FxKind.AESTHETIC, striker, (FxEmitter fallback) -> fallback
            .particle(Particles.FLAME, 24, 0, 0.3D, radius * 0.4D, 0.3D, 0.06D)
            .particle(Particles.LAVA, 8, 0, 0.8D, radius * 0.3D, 0.3D, 0D)
            .sound(Id.minecraft("entity.blaze.shoot"), 0.7F, 0.9F).sound(Id.minecraft("item.firecharge.use"), 0.7F, 1F));
    FxArgs rim = FxArgs.builder().integer("phase", 1)
        .vector("direction", target.location().position().subtract(striker.location().position())).build();
    GuardFx.accent(this, striker, BlockingDeclarations.CUE_INFERNAL_BASH, rim, striker);
  }

  @ConfigDescription("Every landed bash bursts into hellfire: creatures around the target take fire damage and burn, and the bashed target is thrown back further.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the burst around the bashed target, in blocks.", impact = "Higher values catch more of the pack.")
    double radius = 4D;
    @ConfigDoc(value = "Fire damage to each creature in the burst at levels 1, 2 and 3.", impact = "Higher values hurt more.")
    double[] damageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks each creature burns at levels 1, 2 and 3.", impact = "Higher values burn longer.")
    int[] burnTicksByLevel = {100, 140, 180};
    @ConfigDoc(value = "Extra blocks the bashed target is thrown back.", impact = "Higher values throw it further.")
    double knockbackBlocks = 2D;
    @ConfigDoc(value = "Share of the damage a player in the burst takes.", impact = "Higher values hurt players more.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Ticks a player in the burst burns.", impact = "Higher values burn players longer.")
    int playerBurnTicks = 40;
  }
}
