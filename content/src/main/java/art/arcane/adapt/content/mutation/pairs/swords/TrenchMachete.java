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

/** Swords leading Excavation, first ability: Machete's sweep also digs the soft ground in its sphere. */
public final class TrenchMachete extends PairAbility<TrenchMachete.Config> {
  private static final Set<Id> SOFT = Set.of(
      Id.minecraft("grass_block"), Id.minecraft("dirt"), Id.minecraft("coarse_dirt"), Id.minecraft("rooted_dirt"),
      Id.minecraft("podzol"), Id.minecraft("mycelium"), Id.minecraft("sand"), Id.minecraft("red_sand"),
      Id.minecraft("gravel"));

  public TrenchMachete(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
    requires(SwordsMachete.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) <= 0) {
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
    List<BlockRef> dug = Cuttings.sphere(swing.center(), swing.radius(), byLevel(getConfig().blocksByLevel, use.level()),
        (BlockRef block) -> isSoft(block.type()) && !Mutations.farmed(block) && Cuttings.mayCut(this, player, block));
    if (dug.isEmpty()) {
      return Outcome.MISSED;
    }
    Cuttings.each(player, dug, (BlockRef block) -> Cuttings.harvest(player, block, swing.sword()));
    damageHand(player, dug.size());
    cue(swing.center(), new FxCue(SwordsPairCues.TRENCH_MACHETE, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.CLOUD, Math.min(10, dug.size() * 2), 0, 0, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  static boolean isSoft(Id type) {
    return SOFT.contains(type);
  }

  @ConfigDescription("Machete's sweep also digs grass, dirt, sand and gravel into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most soft blocks one swing digs at levels 1, 2 and 3.", impact = "Higher values dig wider trenches per swing.")
    int[] blocksByLevel = {6, 10, 16};

    public Config() {
      cooldownMillisByLevel = new long[]{1_500L, 1_250L, 1_000L};
    }
  }
}
