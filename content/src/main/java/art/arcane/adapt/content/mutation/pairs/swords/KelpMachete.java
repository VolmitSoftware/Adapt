package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsMachete;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Set;

/** Swords leading Seaborne, second ability: Machete cuts kelp and seagrass underwater at a longer reach. */
public final class KelpMachete extends PairAbility<KelpMachete.Config> {
  private static final Id WATER = Id.minecraft("water");
  private static final Id KELP = Id.minecraft("kelp");
  private static final Set<Id> KELP_BLOCKS = Set.of(KELP, Id.minecraft("kelp_plant"));
  private static final Set<Id> SEAGRASS = Set.of(Id.minecraft("seagrass"), Id.minecraft("tall_seagrass"));

  public KelpMachete(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("kelp"));
    requires(SwordsMachete.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachMultiplierByLevel, level), 1) + "x", 1);
  }

  @Handle(priority = EventPriority.LOW, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) <= 0 || !e.player().isInWater()) {
      return;
    }
    SwordsKit.MacheteSwing swing = SwordsKit.macheteSwing(e);
    if (swing != null) {
      fire(swing.player(), null, swing.center(), false, swing);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    SwordsKit.MacheteSwing swing = context(SwordsKit.MacheteSwing.class);
    if (swing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double radius = swing.radius() * byLevel(getConfig().reachMultiplierByLevel, use.level());
    List<BlockRef> cut = Cuttings.sphere(swing.center(), radius, getConfig().maxPlantsPerSwing,
        (BlockRef block) -> isSeaPlant(block.type()) && !Mutations.farmed(block) && Cuttings.mayCut(this, player, block));
    if (cut.isEmpty()) {
      return Outcome.MISSED;
    }
    int kelp = 0;
    for (BlockRef plant : cut) {
      kelp += KELP_BLOCKS.contains(plant.type()) ? 1 : 0;
    }
    Cuttings.each(player, cut, (BlockRef plant) -> plant.setType(WATER, true));
    if (kelp > 0) {
      Cuttings.give(player, List.of(Cuttings.item(KELP, kelp)), swing.center());
    }
    cue(swing.center(), new FxCue(SwordsPairCues.KELP_MACHETE, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.BUBBLE, Math.min(12, cut.size() * 2), 0, 0, 0, 0.4D, 0.05D));
    return Outcome.INSTANT;
  }

  static boolean isSeaPlant(Id type) {
    return KELP_BLOCKS.contains(type) || SEAGRASS.contains(type);
  }

  @ConfigDescription("Machete cuts kelp and seagrass underwater at a longer reach; the kelp goes to your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Machete's reach times this underwater, at levels 1, 2 and 3.", impact = "Higher values cut farther underwater.")
    double[] reachMultiplierByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Most sea plants one swing cuts.", impact = "Higher values cut more per swing.")
    int maxPlantsPerSwing = 24;

    public Config() {
      cooldownMillisByLevel = new long[]{1_500L, 1_250L, 1_000L};
    }
  }
}
