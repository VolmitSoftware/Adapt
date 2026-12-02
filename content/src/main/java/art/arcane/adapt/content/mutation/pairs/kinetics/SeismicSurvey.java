package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryKeenEye;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Kinetics leading Discovery, first ability: a smash outlines the ores, chests and spawners buried below it, through
 * the ground and to you alone.
 */
public final class SeismicSurvey extends PairAbility<SeismicSurvey.Config> {
  private static final Rgb ORE = new Rgb(230, 230, 230);
  private static final Id CUE_ECHO = Id.adapt("kinetics/seismic_echo");

  public SeismicSurvey(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sculk_shrieker"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().depthByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().showTicksByLevel, level) * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, null, p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    List<BlockRef> finds = survey(KineticsKit.ground(p), byLevel(getConfig().depthByLevel, use.level()));
    if (finds.isEmpty()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().showTicksByLevel, use.level());
    ShockPort.current().shock(p.location(), new ShockSpec(getConfig().radius, 0.0D, 10, p));
    cue(p.location(), KineticsKit.cue(CUE_ECHO, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    for (BlockRef find : finds) {
      KeenEyeScan.glimmer(this, p, find, tint(find), ticks);
    }
    return Outcome.lasting(p, ticks);
  }

  private List<BlockRef> survey(BlockRef ground, int depth) {
    List<BlockRef> finds = new ArrayList<>();
    int radius = getConfig().radius;
    for (int dy = 0; dy < depth; dy++) {
      for (int dx = -radius; dx <= radius; dx++) {
        for (int dz = -radius; dz <= radius; dz++) {
          BlockRef block = ground.relative(dx, -dy, dz);
          if (finds.size() < getConfig().maxShown && buried(block)) {
            finds.add(block);
          }
        }
      }
    }
    return finds;
  }

  private static boolean buried(BlockRef block) {
    return KeenEyeScan.isSpawner(block.type()) || ItemKinds.isOre(block.state()) || ItemKinds.isStorage(block.state());
  }

  private static Rgb tint(BlockRef find) {
    if (KeenEyeScan.isSpawner(find.type())) {
      return DiscoveryKeenEye.SPAWNER_COLOR;
    }
    return ItemKinds.isOre(find.state()) ? ORE : DiscoveryKeenEye.CHEST_COLOR;
  }

  @ConfigDescription("A mace smash on the ground shows you the ores, chests and spawners buried below the impact.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Depth searched below the impact at levels 1, 2 and 3, in blocks.", impact = "Higher values find things buried deeper.")
    int[] depthByLevel = {6, 9, 12};
    @ConfigDoc(value = "Time the finds stay shown at levels 1, 2 and 3, in ticks.", impact = "Higher values leave longer to dig to them.")
    int[] showTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Sideways reach of the search around the impact, in blocks.", impact = "Higher values search a wider shaft, at more cost per smash.")
    int radius = 2;
    @ConfigDoc(value = "Most finds shown per smash.", impact = "Higher values show more at once.")
    int maxShown = 24;
  }
}
