package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Blocking leading Axes, second ability: a landed shield bash with an axe in the main hand fells the line behind the
 * target. The target and the creatures in a narrow corridor behind it take the axe's own hit, carry Sundering Cleave's
 * shred, and mobs are knocked flat for a moment.
 */
public final class FellingBash extends ShieldAbility<FellingBash.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  private static final Id BREAK_WOODEN_DOOR = Id.minecraft("entity.zombie.break_wooden_door");

  public FellingBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("diamond_axe"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lineLengthByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().damageShareByLevel, level), 0), 2);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    if (ItemKinds.isAxe(striker.inventory().mainHand())) {
      fire(striker, target, target.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef primary = use.target();
    ItemRef axe = p.inventory().mainHand();
    if (primary == null || !ItemKinds.isAxe(axe) || !strikable(p, primary)) {
      return Outcome.MISSED;
    }
    Vec3 push = primary.location().position().subtract(p.location().position()).withY(0D);
    if (push.lengthSquared() < 1.0E-6D) {
      push = GuardFx.level(p);
    }
    Vec3 along = push.normalize();
    int level = use.level();
    Config c = getConfig();
    double damage = AxeThrow.meleeBaseDamage(axe.type()) * byLevel(c.damageShareByLevel, level);
    List<LivingRef> felled = new ArrayList<>();
    felled.add(primary);
    felled.addAll(line(p, primary, along, byLevel(c.lineLengthByLevel, level), c.maxTargets - 1));
    for (LivingRef target : felled) {
      AbilityDamage.deal(target, damage, p);
      AxesKit.addSunder(p, target, c.shredStacks);
      fell(p, target, along);
    }
    GuardFx.cue(this, primary, BlockingDeclarations.CUE_FELLING_BASH, FxArgs.builder().vector("direction", along)
            .number("length", byLevel(c.lineLengthByLevel, level)).integer("count", felled.size())
            .id("block", Id.minecraft("oak_log")).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
          fx.chord(BREAK_WOODEN_DOOR, 0.3F, 1.3F, Sounds.BLOCK_WOOD_BREAK, 0.6F, 0.9F);
          fx.line(GuardFx.crack(Id.minecraft("oak_log")), along.x() * 3D, 0.4D, along.z() * 3D, 8);
          fx.sound(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.0F);
        });
    return Outcome.INSTANT;
  }

  /** The creatures in the corridor behind the target, nearest first, at most {@code room} of them. */
  private List<LivingRef> line(PlayerRef p, LivingRef primary, Vec3 along, double length, int room) {
    Config c = getConfig();
    Vec3 start = primary.location().position();
    Vec3 mid = start.add(along.multiply(length * 0.5D));
    double reach = (length * 0.5D) + c.lineWidth;
    List<LivingRef> hits = new ArrayList<>();
    for (EntityRef entity : p.world().entitiesIn(Box.around(mid.add(0D, c.lineHeight * 0.5D, 0D), reach, c.lineHeight * 0.5D + 1D, reach),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.uuid().equals(p.uuid())
            && !candidate.uuid().equals(primary.uuid()))) {
      LivingRef target = (LivingRef) entity;
      Vec3 offset = target.location().position().subtract(start);
      double ahead = offset.withY(0D).dot(along);
      double aside = Math.abs(offset.withY(0D).dot(new Vec3(-along.z(), 0D, along.x())));
      if (ahead <= 0D || ahead > length || aside > c.lineWidth * 0.5D || Math.abs(offset.y()) > c.lineHeight
          || target.isDead() || !target.isValid() || !strikable(p, target)) {
        continue;
      }
      hits.add(target);
    }
    hits.sort(Comparator.comparingDouble((LivingRef t) -> t.location().position().subtract(start).withY(0D).dot(along)));
    return hits.size() > room ? hits.subList(0, Math.max(0, room)) : hits;
  }

  private boolean strikable(PlayerRef p, LivingRef target) {
    return TargetRules.harmable(this, p, target) && !isProtectedFriendly(p, target)
        && (target instanceof PlayerRef || !TargetRules.claimed(target));
  }

  /** Mobs are shoved down the line and held flat; players only take the knockback. */
  private void fell(PlayerRef p, LivingRef target, Vec3 along) {
    Config c = getConfig();
    boolean player = target instanceof PlayerRef;
    Loc from = Loc.of(target.world(), target.location().position().subtract(along));
    BlockingBash.impact(target, from, along, c.knockbackBlocks * c.knockbackSpeedPerBlock, c.knockbackLift, 1, 0);
    target.removeEffect(SLOWNESS);
    if (!player) {
      target.addEffect(EffectInstance.of(SLOWNESS, c.knockdownTicks, c.slownessAmplifier).withParticles(false));
      target.addEffect(EffectInstance.of(JUMP_BOOST, c.knockdownTicks, c.noJumpAmplifier).withParticles(false));
    }
  }

  @ConfigDescription("A shield bash with an axe in hand fells the line behind the target: each creature in it takes the axe's hit, its armor splits, and mobs are knocked flat.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Length of the felled line behind the target at levels 1, 2 and 3, in blocks.", impact = "Higher values reach farther down a corridor.")
    double[] lineLengthByLevel = {5D, 6D, 7D};
    @ConfigDoc(value = "Share of the axe's own melee damage each creature takes at levels 1, 2 and 3.", impact = "Higher values hit the line harder.")
    double[] damageShareByLevel = {0.7D, 0.85D, 1D};
    @ConfigDoc(value = "Most creatures one bash fells, the target included.", impact = "Higher values clear bigger columns.")
    int maxTargets = 6;
    @ConfigDoc(value = "Width of the line, in blocks.", impact = "Higher values catch creatures farther to the side.")
    double lineWidth = 2D;
    @ConfigDoc(value = "Height the line reaches above and below the target's feet, in blocks.", impact = "Higher values catch creatures on other levels.")
    double lineHeight = 2D;
    @ConfigDoc(value = "Sundering Cleave shred stacks each felled creature gains.", impact = "Higher values split armor faster.")
    int shredStacks = 2;
    @ConfigDoc(value = "How far a felled creature is knocked back, in blocks.", impact = "Higher values throw creatures farther.")
    double knockbackBlocks = 2D;
    @ConfigDoc(value = "Knockback speed per block of knockback, as Bulwark Bash pushes.", impact = "Higher values push harder.")
    double knockbackSpeedPerBlock = 0.45D;
    @ConfigDoc(value = "Upward push of the knockback.", impact = "Higher values tip creatures off their feet.")
    double knockbackLift = 0.2D;
    @ConfigDoc(value = "Ticks a felled mob is held down.", impact = "Higher values keep mobs flat longer.")
    int knockdownTicks = 30;
    @ConfigDoc(value = "Slowness amplifier of a felled mob; 3 is Slowness IV.", impact = "Higher values slow mobs more.")
    int slownessAmplifier = 3;
    @ConfigDoc(value = "Jump Boost amplifier that stops a felled mob jumping.", impact = "Leave high enough to cancel the jump.")
    int noJumpAmplifier = 128;
  }
}
