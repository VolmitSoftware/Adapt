package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.platform.item.ItemRef;
import java.util.ArrayList;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/** Kinetics leading Excavation, first ability: a smash on soft ground blows out a crater and flings clods. */
public final class CraterSmash extends PairAbility<CraterSmash.Config> {
  private static final Id CUE_CRATER = Id.adapt("kinetics/crater_smash");
  public CraterSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rooted_dirt"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().widthByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().clodsByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p == null || getActiveLevel(p) <= 0) {
      return;
    }
    BlockRef ground = KineticsKit.ground(p);
    if (!KineticsKit.soft(ground.type())) {
      return;
    }
    fire(p, e.target(), ground.location(), Mutations.farmed(ground), ground);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef ground = context(BlockRef.class);
    if (ground == null) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    int broken = crater(p, ground, byLevel(getConfig().widthByLevel, use.level()));
    if (broken <= 0) {
      return Outcome.MISSED;
    }
    Loc origin = ground.center().add(0D, 0.6D, 0D);
    ShockPort.current().shock(origin, new ShockSpec(byLevel(getConfig().widthByLevel, use.level()) * 0.5D + 1D, 1D, 6, p));
    List<LivingRef> foes = KineticsKit.foes(this, p, origin, getConfig().clodRange,
        Math.min(broken, byLevel(getConfig().clodsByLevel, use.level())));
    for (LivingRef foe : foes) {
      foe.damage(getConfig().clodDamage, p);
      Vec3 away = foe.location().position().subtract(origin.position()).withY(0D);
      if (away.lengthSquared() > 1.0E-6D) {
        foe.setVelocity(foe.velocity().add(away.normalize().multiply(0.3D).withY(0.2D)));
      }
      cue(origin, KineticsKit.cue(CUE_CRATER, this), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> Looks.tetherRig(this, origin, foe.location().add(0D, 1D, 0D), 8,
          Rgb.of(0xE0D4BC), FxKind.AESTHETIC, p));
    }
    cue(origin, KineticsKit.cue(CUE_CRATER, this), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
      MotionRigs.crack(this, origin, 2.0D, 30, FxKind.AESTHETIC, p);
      fx.particle(Particles.POOF, 10, 0, 0.2D, 0, 0.6D, 0.05D).sound(Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 0.7F);
    });
    return Outcome.INSTANT;
  }

  private int crater(PlayerRef p, BlockRef ground, int width) {
    int low = -((width - 1) / 2);
    int high = width / 2;
    if (BreakWavePort.current().available()) {
      ItemRef tool = ItemKinds.isShovel(p.inventory().offHand()) ? p.inventory().offHand() : p.inventory().mainHand();
      List<BlockRef> soft = new ArrayList<>();
      for (int ring = 0; ring <= Math.max(-low, high); ring++) {
        for (int dx = low; dx <= high; dx++) {
          for (int dz = low; dz <= high; dz++) {
            BlockRef block = ground.relative(dx, 0, dz);
            if (Math.max(Math.abs(dx), Math.abs(dz)) == ring && KineticsKit.soft(block.type())
                && !Mutations.farmed(block) && canBlockBreak(p, block.location())) {
              soft.add(block);
            }
          }
        }
      }
      if (!soft.isEmpty() && BreakWavePort.current().start(p, soft, new BreakWaveSpec(Math.max(1, width), 1,
          (BlockRef block) -> block.breakNaturally(tool), null))) {
        return soft.size();
      }
    }
    int broken = 0;
    for (int dx = low; dx <= high; dx++) {
      for (int dz = low; dz <= high; dz++) {
        BlockRef block = ground.relative(dx, 0, dz);
        if (KineticsKit.soft(block.type()) && !Mutations.farmed(block) && canBlockBreak(p, block.location())
            && block.breakNaturally(ItemKinds.isShovel(p.inventory().offHand()) ? p.inventory().offHand()
            : p.inventory().mainHand())) {
          broken++;
        }
      }
    }
    return broken;
  }

  @ConfigDescription("A mace smash on soft ground blows out a crater and flings clods at mobs nearby.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Crater width at levels 1, 2 and 3, in blocks.", impact = "Higher values dig out more ground per smash.")
    int[] widthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most clods flung at levels 1, 2 and 3; never more than the blocks broken.", impact = "Higher values hit more mobs.")
    int[] clodsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Damage each clod deals.", impact = "Higher values make the clods hurt more.")
    double clodDamage = 3D;
    @ConfigDoc(value = "Reach of the clods from the crater, in blocks.", impact = "Higher values hit mobs farther away.")
    double clodRange = 8D;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 4_000L, 4_000L};
    }
  }
}
