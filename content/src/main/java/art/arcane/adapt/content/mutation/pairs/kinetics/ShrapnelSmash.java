package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

/** Kinetics leading Architect, first ability: a high smash throws blocks from your off hand at the mobs around you as Brickbats. */
public final class ShrapnelSmash extends PairAbility<ShrapnelSmash.Config> {
  private static final Id CUE_SHARD = Id.adapt("kinetics/shrapnel");
  public ShrapnelSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flower_pot"));
    requires(KineticsWindburst.ID, ArchitectBrickbat.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().blocksPerDamageByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p == null || getActiveLevel(p) <= 0 || p.fallDistance() < getConfig().minFallDistance
        || KineticsKit.learned(KineticsWindburst.ID, p) <= 0 || KineticsKit.learned(ArchitectBrickbat.ID, p) <= 0) {
      return;
    }
    ItemRef off = p.inventory().offHand();
    if (off != null && !off.isEmpty() && AdaptApi.platform().host().items().isBlock(off.type())) {
      fire(p, e.target(), p.location(), false, (double) p.fallDistance());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Double fall = context(Double.class);
    ItemRef off = p.inventory().offHand();
    if (fall == null || off == null || off.isEmpty()) {
      return Outcome.MISSED;
    }
    int cap = Math.min(off.amount(), byLevel(getConfig().blocksByLevel, use.level()));
    List<LivingRef> foes = KineticsKit.foes(this, p, p.location(), getConfig().radius, cap);
    if (foes.isEmpty()) {
      return Outcome.MISSED;
    }
    double damage = getConfig().baseDamage + Math.floor(fall / byLevel(getConfig().blocksPerDamageByLevel, use.level()));
    Loc from = p.location().add(0D, 1D, 0D);
    for (LivingRef foe : foes) {
      foe.damage(damage, p);
      Vec3 aim = foe.location().add(0D, foe.height() * 0.5D, 0D).position().subtract(from.position());
      if (aim.lengthSquared() > 1.0E-6D) {
        ThrownPort.current().throwBlock(p, AdaptApi.platform().host().items().blockState(off.type()), from,
            aim.normalize().multiply(0.9D), ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK).spin(40D).gravity(0.0D)
                .lifetimeTicks((int) Math.ceil(aim.length() / 0.9D) + 1).build());
      }
      cue(from, new FxCue(CUE_SHARD, KineticsKit.args(this).id("block", off.type()).vector("direction", aim)
          .number("distance", aim.length()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> Looks.tetherRig(this, from, foe.location().add(0D, 1D, 0D), 7, Rgb.of(0xFFFFFF),
          FxKind.AESTHETIC, p));
    }
    int left = off.amount() - foes.size();
    p.inventory().setOffHand(left > 0 ? off.copyWithAmount(left) : AdaptApi.platform().host().items().empty());
    return Outcome.INSTANT;
  }

  @ConfigDescription("A mace smash past Windburst's height throws blocks from your off hand at the mobs around you as Brickbats.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks thrown at levels 1, 2 and 3.", impact = "Higher values hit more mobs.")
    int[] blocksByLevel = {2, 4, 6};
    @ConfigDoc(value = "Blocks of fall for each extra point of damage at levels 1, 2 and 3.", impact = "Lower values make high smashes hit harder.")
    int[] blocksPerDamageByLevel = {4, 3, 2};
    @ConfigDoc(value = "Damage each thrown block deals before the fall adds to it.", impact = "Higher values make every block hurt more.")
    double baseDamage = 2D;
    @ConfigDoc(value = "Reach of the throw around you, in blocks.", impact = "Higher values hit mobs farther away.")
    double radius = 6D;
    @ConfigDoc(value = "Least fall distance for the throw, in blocks; Windburst's height.", impact = "Higher values need a higher drop.")
    double minFallDistance = 3D;
  }
}
