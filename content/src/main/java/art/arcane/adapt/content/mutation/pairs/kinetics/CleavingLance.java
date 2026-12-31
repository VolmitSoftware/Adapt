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
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Kinetics leading Axes, third ability: a running spear hit cleaves like an axe. Every other creature in a cone in
 * front of you takes a share of the charge hit and a Sunder stack.
 */
public final class CleavingLance extends PairAbility<CleavingLance.Config> {
  static final Id CUE = Id.adapt("kinetics/cleaving_lance");
  private static final Id SWEEP = Id.minecraft("entity.player.attack.sweep");
  private final Map<UUID, KineticsKit.Run> runs = playerState();
  private final Map<UUID, Long> swung = playerState();

  public CleavingLance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().depthByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().sunderStacks, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      KineticsKit.track(runs, e);
    }
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing() || e.damage() <= 0D) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null || KineticsKit.speed(runs, combat.attacker()) < getConfig().minSpeed) {
      return;
    }
    long tick = AdaptApi.clock().tick();
    Long last = swung.put(combat.attacker().uuid(), tick);
    if (last != null && last == tick) {
      return;
    }
    fire(combat.attacker(), combat.target(), combat.target().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef primary = use.target();
    PlayerRef p = use.player();
    if (e == null || primary == null) {
      return Outcome.MISSED;
    }
    Vec3 facing = p.location().direction().withY(0D);
    if (facing.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    double depth = byLevel(getConfig().depthByLevel, use.level());
    List<LivingRef> cone = cone(p, primary, facing.normalize(), depth, getConfig().coneDegrees);
    if (cone.isEmpty()) {
      return Outcome.MISSED;
    }
    double share = e.damage() * byLevel(getConfig().shareByLevel, use.level());
    for (LivingRef foe : cone) {
      AdaptApi.scheduler().runEntity(foe, () -> {
        if (!foe.isValid() || foe.isDead()) {
          return;
        }
        AbilityDamage.deal(foe, share, p);
        for (int i = 0; i < getConfig().sunderStacks; i++) {
          AxeSunder.stack(p, foe);
        }
        chip(p, foe);
      });
    }
    cue(p.location(), new FxCue(CUE, KineticsKit.args(this).integer("phase", 0).number("depth", depth)
            .number("degrees", getConfig().coneDegrees).vector("direction", facing).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.SWEEP_ATTACK, 1, facing.x() * 1.2D, 1D, facing.z() * 1.2D, 0D, 0D)
            .sound(SWEEP, 0.7F, 0.8F));
    return Outcome.QUIET;
  }

  /** Creatures other than {@code primary} within {@code depth} and inside the cone around {@code facing}, nearest first. */
  List<LivingRef> cone(PlayerRef p, LivingRef primary, Vec3 facing, double depth, double degrees) {
    double cosine = Math.cos(Math.toRadians(degrees / 2D));
    List<LivingRef> found = new ArrayList<>();
    for (LivingRef foe : KineticsKit.foes(this, p, p.location(), depth, KineticsKit.MAX_CREATURES)) {
      if (foe.uuid().equals(primary.uuid()) || !TargetRules.harmable(this, p, foe)) {
        continue;
      }
      Vec3 to = foe.location().position().subtract(p.location().position()).withY(0D);
      if (to.lengthSquared() > 1.0E-6D && to.normalize().dot(facing) >= cosine) {
        found.add(foe);
      }
    }
    return found;
  }

  /** Steel chips off the struck foe's armor, toward the lance. */
  private void chip(PlayerRef p, LivingRef foe) {
    Loc chest = foe.location().add(0D, foe.height() * 0.6D, 0D);
    cue(chest, new FxCue(CUE, KineticsKit.args(this).integer("phase", 1)
            .vector("direction", chest.position().subtract(p.location().position())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.AXES_STEEL, 5, 0.25D, 0.5F));
  }

  @ConfigDescription("Running spear hits cleave: creatures in front of you share the hit and lose armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far in front of you the cleave reaches at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more of a line.")
    double[] depthByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Share of the charge hit each other creature in the cone takes at levels 1, 2 and 3.", impact = "Higher values make the cleave hurt more.")
    double[] shareByLevel = {0.5D, 0.65D, 0.8D};
    @ConfigDoc(value = "Width of the cone, in degrees.", impact = "Higher values catch creatures farther to the sides.")
    double coneDegrees = 90D;
    @ConfigDoc(value = "Sunder stacks each creature in the cone takes.", impact = "Higher values strip more armor per charge.")
    int sunderStacks = 1;
    @ConfigDoc(value = "Least run speed for a charge hit, in blocks per tick.", impact = "Higher values need a faster run.")
    double minSpeed = 0.12D;
  }
}
