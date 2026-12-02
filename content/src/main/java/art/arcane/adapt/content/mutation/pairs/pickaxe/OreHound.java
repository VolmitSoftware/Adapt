package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BlockScan;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Pickaxes leading Taming, first ability: breaking an ore sends your nearest wolf to the next block of that ore
 * nearby, where it sits, and the ore glows for you for a few seconds.
 */
public final class OreHound extends PairAbility<OreHound.Config> {
  private static final Id WOLF = Id.minecraft("wolf");

  public OreHound(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_foot"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().searchRadiusByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PickaxeSignals.clearShown(this, e);
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (getActiveLevel(player) <= 0 || !PickaxeVein.isOre(block.type()) || PickaxeSignals.veinBreak(e)
        || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    MobRef wolf = nearestWolf(player, getConfig().wolfRadius);
    if (wolf != null) {
      fire(player, wolf, block.location(), false, block.type());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Id ore = context(Id.class);
    if (ore == null || !(use.target() instanceof MobRef wolf) || use.at() == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Id family = PickaxeVein.veinFamily(ore);
    Loc mined = use.at();
    BlockScan.around(mined)
        .radius(byLevel(getConfig().searchRadiusByLevel, use.level()))
        .denseRadius(4)
        .maxSamples(2048)
        .maxResults(2)
        .matching((Id type) -> PickaxeVein.veinFamily(type).equals(family))
        .onComplete((BlockScan.Result result) -> AdaptApi.scheduler().runEntity(player,
            () -> send(player, wolf, mined, result.matches())))
        .build()
        .submit(this, player.uuid());
    return Outcome.INSTANT;
  }

  private void send(PlayerRef player, MobRef wolf, Loc mined, List<BlockScan.Match> found) {
    for (BlockScan.Match match : found) {
      if (match.x() == mined.blockX() && match.y() == mined.blockY() && match.z() == mined.blockZ()) {
        continue;
      }
      Loc ore = match.center(player.world());
      PickaxeQuarrySense.showOre(this, player, new Loc(player.world(), match.x(), match.y(), match.z()), match.block(),
          PickaxeQuarrySense.oreColor(match.block()), getConfig().glowTicks);
      if (wolf.isValid()) {
        AdaptApi.platform().host().animals().setSitting(wolf, false);
        wolf.pathTo(ore, getConfig().wolfSpeed);
        AdaptApi.scheduler().runEntity(wolf, () -> AdaptApi.platform().host().animals().setSitting(wolf, true),
            getConfig().sitAfterTicks);
      }
      return;
    }
  }

  @Nullable MobRef nearestWolf(PlayerRef player, double radius) {
    MobRef best = null;
    double bestDistance = radius * radius;
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (!(entity instanceof MobRef mob) || !WOLF.equals(entity.type()) || !player.uuid().equals(entity.tameOwner())
          || !entity.isValid()) {
        continue;
      }
      double distance = entity.location().distanceSquared(player.location());
      if (distance <= bestDistance) {
        best = mob;
        bestDistance = distance;
      }
    }
    return best;
  }

  @ConfigDescription("Breaking an ore sends your nearest wolf to the next block of that ore and lights it up.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks searched for the next ore at levels 1, 2 and 3.", impact = "Higher values find ore farther away but read more blocks.")
    int[] searchRadiusByLevel = {8, 12, 16};
    @ConfigDoc(value = "Blocks within which your wolf answers.", impact = "Higher values call wolves from farther away.")
    double wolfRadius = 24D;
    @ConfigDoc(value = "Speed your wolf runs to the ore.", impact = "Higher values get it there sooner.")
    double wolfSpeed = 1.2D;
    @ConfigDoc(value = "Ticks after setting off that your wolf sits down.", impact = "Raise it if wolves sit before they arrive.")
    long sitAfterTicks = 60L;
    @ConfigDoc(value = "Ticks the found ore glows.", impact = "Higher values keep it lit longer.")
    int glowTicks = 100;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
