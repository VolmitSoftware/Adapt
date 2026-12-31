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
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.sword.SwordsMachete;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Swords leading Herbalism, first ability: Machete swings reap ripe crops in their sphere and replant them. */
public final class ReapingMachete extends PairAbility<ReapingMachete.Config> {
  private static final Set<Id> CROPS = Set.of(Id.minecraft("wheat"), Id.minecraft("carrots"), Id.minecraft("potatoes"),
      Id.minecraft("beetroots"), Id.minecraft("nether_wart"));

  public ReapingMachete(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat"));
    requires(SwordsMachete.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().replantChanceByLevel, level), 0), 1);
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
    List<BlockRef> ripe = Cuttings.sphere(swing.center(), swing.radius(), getConfig().maxCropsPerSwing,
        (BlockRef block) -> CROPS.contains(block.type()) && HerbalismHarvest.isMature(block)
            && !Mutations.farmedHarvest(block) && Cuttings.mayCut(this, player, block));
    if (ripe.isEmpty()) {
      return Outcome.MISSED;
    }
    double chance = byLevel(getConfig().replantChanceByLevel, use.level());
    Cuttings.each(player, ripe,
        (BlockRef crop) -> reap(player, crop, swing.sword(), ThreadLocalRandom.current().nextDouble() < chance));
    cue(swing.center(), new FxCue(SwordsPairCues.REAPING_MACHETE, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.HAPPY_VILLAGER, Math.min(8, ripe.size() * 2), 0, 0, 0, 0.4D, 0D));
    return Outcome.INSTANT;
  }

  private static void reap(PlayerRef player, BlockRef crop, ItemRef sword, boolean replant) {
    BlockStateRef state = crop.state();
    List<ItemRef> drops = new ArrayList<>(crop.drops(sword, player));
    if (replant && takeSeed(drops, state.placementItem())) {
      crop.setState(state.with("age", "0"), true);
    } else {
      crop.setType(Id.minecraft("air"), true);
    }
    Cuttings.give(player, drops, crop.center());
  }

  /** Takes one {@code seed} out of {@code drops} to plant again; false when none dropped. */
  static boolean takeSeed(List<ItemRef> drops, Id seed) {
    for (int i = 0; i < drops.size(); i++) {
      ItemRef drop = drops.get(i);
      if (drop != null && !drop.isEmpty() && drop.type().equals(seed)) {
        if (drop.amount() <= 1) {
          drops.remove(i);
        } else {
          drops.set(i, drop.copyWithAmount(drop.amount() - 1));
        }
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Machete swings reap ripe crops in their sphere into your inventory and replant some of them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of reaped crops planted again at levels 1, 2 and 3.", impact = "Higher values leave more of the field replanted.")
    double[] replantChanceByLevel = {0.75D, 0.9D, 1D};
    @ConfigDoc(value = "Most crops one swing reaps.", impact = "Higher values reap more per swing.")
    int maxCropsPerSwing = 16;

    public Config() {
      cooldownMillisByLevel = new long[]{1_500L, 1_250L, 1_000L};
    }
  }
}
