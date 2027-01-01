package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationLoot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBoneHarvest;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * TragOul leading Excavation, first ability: a kill on dirt, sand or gravel sinks the corpse into a grave. Digging the
 * grave with a shovel rolls Grave Digger's bone loot again, and at level 3 grants a Bone Harvest globe's boon.
 */
public final class ShallowGrave extends PairAbility<ShallowGrave.Config> {
  private static final int MARKER_TICKS = 6000;
  private final Map<UUID, Deque<Grave>> graves = playerState();
  private final ExcavationLoot loot = new ExcavationLoot();

  public ShallowGrave(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rollsByLevel, level), 1);
    statLore(v, byLevel(getConfig().gravesByLevel, level), 2);
    statLore(v, onOff(level >= getConfig().globeLevel), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || getActiveLevel(killer) <= 0 || Mutations.farmed(killer, e.entity())) {
      return;
    }
    BlockRef ground = e.entity().world().blockAt(e.entity().location()).relative(0, -1, 0);
    if (!graveGround(ground.type()) || !canBlockBreak(killer, ground.location())) {
      return;
    }
    Deque<Grave> dug = graves.computeIfAbsent(killer.uuid(), (UUID id) -> new ArrayDeque<>());
    synchronized (dug) {
      dug.removeIf((Grave grave) -> grave.world().equals(ground.world().uid()) && grave.at().equals(ground.pos()));
      dug.addLast(new Grave(ground.world().uid(), ground.pos()));
      while (dug.size() > byLevel(getConfig().gravesByLevel, getActiveLevel(killer))) {
        dug.removeFirst();
      }
    }
    BlockRef marker = ground.relative(0, 1, 0);
    if (TragoulCues.registered() && marker.isAir() && canBlockPlace(killer, marker.location())
        && TragOulDeclarations.SHALLOW_GRAVE.place(marker, MARKER_TICKS)) {
      TragoulCues.play(this, marker.center(), TragOulDeclarations.CUE_GRAVE, FxArgs.EMPTY, FxPriority.TRANSITION, killer,
          (FxEmitter fx) -> fx.sound(Sounds.BLOCK_GRAVEL_BREAK, 0.6F, 0.6F));
      return;
    }
    fx(ground.location().add(0.5D, 1.05D, 0.5D), FxPriority.TRANSITION, FxKind.AESTHETIC, killer)
        .burst(Particles.ASH, 8, 0.3D)
        .sound(Sounds.BLOCK_GRAVEL_BREAK, 0.6F, 0.6F);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    Deque<Grave> dug = graves.get(player.uuid());
    if (e.isCancelled() || dug == null || getActiveLevel(player) <= 0 || !shovel(player.inventory().mainHand())) {
      return;
    }
    BlockRef block = e.block();
    if (TragOulDeclarations.SHALLOW_GRAVE.is(block)) {
      block = block.relative(0, -1, 0);
    }
    if (!canBlockBreak(player, block.location())) {
      return;
    }
    BlockRef dugAt = block;
    boolean found;
    synchronized (dug) {
      found = dug.removeIf((Grave grave) -> grave.world().equals(dugAt.world().uid()) && grave.at().equals(dugAt.pos()));
    }
    if (found) {
      BlockRef above = dugAt.relative(0, 1, 0);
      if (TragOulDeclarations.SHALLOW_GRAVE.is(above) && canBlockBreak(player, above.location())) {
        TragOulDeclarations.SHALLOW_GRAVE.remove(above);
      }
      fire(player, null, dugAt.location(), Mutations.farmed(dugAt), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockBreakEvent dig = context(BlockBreakEvent.class);
    Loc at = use.at();
    if (dig == null || at == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockRef block = at.world().blockAt(at);
    int rolls = byLevel(getConfig().rollsByLevel, use.level());
    for (int roll = 0; roll < rolls; roll++) {
      ExcavationLoot.Roll drawn = loot.roll(ExcavationFinds.BONE_TABLE, ThreadLocalRandom.current());
      if (drawn != null) {
        ExcavationFinds.unearthBones(this, player, block.location().add(0.5D, 0.5D, 0.5D), drawn);
      }
    }
    TragoulBoneHarvest harvest = PairAbility.owned(TragoulBoneHarvest.ID, TragoulBoneHarvest.class);
    if (use.level() >= getConfig().globeLevel && harvest != null && harvest.isEnabled()) {
      harvest.applyBuff(player, ThreadLocalRandom.current().nextBoolean(), Math.max(1, harvest.getMaxLevel()));
    }
    return Outcome.INSTANT;
  }

  private static boolean graveGround(Id type) {
    return ExcavationFinds.isGraveSoil(type) || ExcavationFinds.isTreasureBlock(type);
  }

  private static boolean shovel(ItemRef item) {
    return item != null && !item.isEmpty() && item.type().path().endsWith("_shovel");
  }

  private record Grave(UUID world, BlockPos at) {
  }

  @ConfigDescription("Dig up a kill on soft ground for two to four extra Grave Digger rolls. Keep up to twelve graves and gain a Bone Harvest boon at top rank.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra Grave Digger loot rolls a dug grave gives at levels 1, 2 and 3.", impact = "Higher values give more loot per grave.")
    int[] rollsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Most open graves at once at levels 1, 2 and 3; the oldest closes first.", impact = "Higher values keep more graves waiting.")
    int[] gravesByLevel = {4, 8, 12};
    @ConfigDoc(value = "Lowest level at which a dug grave also grants a Bone Harvest globe's boon.", impact = "Lower values bring the globe sooner.")
    int globeLevel = 3;
  }
}
