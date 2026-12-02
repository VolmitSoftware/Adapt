package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Ranged leading Discovery, third ability: an arrow into suspicious sand or gravel brushes it out at once, the find
 * rolled as Archaeologist rolls its bonus finds, and Fetch Shot brings it to you. The block's own buried item stays
 * out of reach of the server, so the roll stands in for it.
 */
public final class BrushShot extends PairAbility<BrushShot.Config> {
  private static final Map<Id, Id> BRUSHED = Map.of(Id.minecraft("suspicious_sand"), Id.minecraft("sand"),
      Id.minecraft("suspicious_gravel"), Id.minecraft("gravel"));

  public BrushShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brush"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().rareChance, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || !BRUSHED.containsKey(e.hitBlock().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hitBlock().center(), Mutations.farmed(e.hitBlock()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    BlockRef block = e.hitBlock();
    Id plain = BRUSHED.get(block.type());
    if (plain == null || !canBlockBreak(player, block.location())) {
      return Outcome.MISSED;
    }
    block.setType(plain, true);
    ItemRef find = DiscoveryArchaeologist.rollReward(ThreadLocalRandom.current().nextDouble() < getConfig().rareChance);
    ArrowShots.flyHome(find, block.center(), player);
    for (ItemRef leftover : player.inventory().addItem(find)) {
      player.world().dropItemNaturally(player.location().position(), leftover);
    }
    cue(block.center(), FxCue.of(RangedPairCues.BRUSH_SHOT), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.ENCHANT, 10, 0.4D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("An arrow into suspicious sand or gravel brushes it out at once and brings you the find.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Chance the find is one of Archaeologist's rare rewards.", impact = "Higher values turn up rare finds more often.")
    double rareChance = 0.15D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 7_000L, 4_000L};
    }
  }
}
