package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

/**
 * TragOul leading Herbalism, second ability: servants standing idle on farmland harvest the ripe crops around them
 * and replant them, one crop each per pulse, as Harvest &amp; Replant does.
 */
public final class FieldHands extends PairAbility<FieldHands.Config> {
  private static final Id FARMLAND = Id.minecraft("farmland");

  private final ServantWindows windows = new ServantWindows();

  public FieldHands(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wooden_hoe"));
    setInterval(2000);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> tend(player));
      }
    }
  }

  private void tend(PlayerRef player) {
    int level = getActiveLevel(player);
    TragoulSkeletalServant pack = ServantRaises.pack();
    if (level <= 0 || pack == null) {
      return;
    }
    List<Harvest> harvests = new ArrayList<>();
    Set<BlockPos> picked = new HashSet<>();
    int reach = (int) Math.round(byLevel(getConfig().reachByLevel, level));
    for (MobRef servant : pack.servants(player.uuid())) {
      if (harvests.size() >= getConfig().maxServants) {
        break;
      }
      if (!servant.isValid() || servant.target() != null) {
        continue;
      }
      Loc at = servant.location();
      if (!at.sameWorld(player.location()) || !AdaptApi.scheduler().owns(at)) {
        continue;
      }
      BlockRef feet = at.world().blockAt(at);
      if (!FARMLAND.equals(feet.type()) && !FARMLAND.equals(feet.relative(0, -1, 0).type())) {
        continue;
      }
      BlockRef crop = ripe(player, at.world(), at, reach, picked);
      if (crop != null) {
        picked.add(crop.pos());
        harvests.add(new Harvest(servant, crop));
      }
    }
    if (harvests.isEmpty()) {
      return;
    }
    if (windows.isOpen(player)) {
      harvest(player, harvests);
    } else {
      fire(player, null, harvests.get(0).crop().location(), false, new Crew(harvests));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Crew crew = context(Crew.class);
    if (crew == null || crew.harvests().isEmpty()) {
      return Outcome.MISSED;
    }
    harvest(use.player(), crew.harvests());
    windows.open(use.player(), getConfig().windowTicks);
    return Outcome.lasting(use.player(), getConfig().windowTicks);
  }

  private void harvest(PlayerRef player, List<Harvest> harvests) {
    for (Harvest harvest : harvests) {
      BlockRef crop = harvest.crop();
      if (!HerbalismHarvest.isMature(crop)) {
        continue;
      }
      BlockStateRef state = crop.state();
      Loc drop = crop.location().add(0.5D, 0.3D, 0.5D);
      for (ItemRef item : crop.drops(AdaptApi.platform().host().items().empty(), harvest.servant())) {
        if (TragoulCues.flyIn(item, drop, player)) {
          for (ItemRef left : player.inventory().addItem(item)) {
            player.world().dropItemNaturally(player.location().position(), left);
          }
        } else {
          crop.world().dropItemNaturally(drop.position(), item);
        }
      }
      crop.setState(state.with("age", "0"), true);
      harvest.servant().lookAt(drop);
      AccentPort accents = AccentPort.current();
      if (accents.available()) {
        accents.play(harvest.servant(), AccentPort.Accent.CROUCH);
        accents.play(harvest.servant(), AccentPort.Accent.SWING);
      }
      TragoulCues.play(this, drop, TragOulDeclarations.CUE_FIELD_PLUCK,
          FxArgs.builder().vector("direction", player.location().position().subtract(drop.position())).build(),
          FxPriority.AMBIENT, player, (FxEmitter fx) -> fx
              .burst(Particles.HAPPY_VILLAGER, 4, 0.3D)
              .sound(Sounds.ITEM_CROP_PLANT, 0.6F, 1F));
    }
  }

  private @Nullable BlockRef ripe(PlayerRef player, WorldRef world, Loc at, int reach, Set<BlockPos> picked) {
    // Walk the perimeter of each square once, starting at the servant's feet.
    for (int radius = 0; radius <= reach; radius++) {
      for (int dx = -radius; dx <= radius; dx++) {
        int step = Math.abs(dx) == radius ? 1 : 2 * radius;
        for (int dz = -radius; dz <= radius; dz += step) {
          int x = at.blockX() + dx;
          int z = at.blockZ() + dz;
          if (!world.isChunkLoaded(x >> 4, z >> 4) || !AdaptApi.scheduler().owns(at.add(dx, 0D, dz))) {
            continue;
          }
          for (int dy = -1; dy <= 1; dy++) {
            int y = at.blockY() + dy;
            if (y < world.minHeight() || y >= world.maxHeight()) {
              continue;
            }
            BlockRef block = world.blockAt(x, y, z);
            if (HerbalismGrowables.isCrop(block.type()) && HerbalismHarvest.isMature(block)
                && !picked.contains(block.pos()) && !Mutations.farmedHarvest(block)
                && canBlockBreak(player, block.location()) && HerbalismGrowthPulses.mayGrow(this, player, block)) {
              return block;
            }
          }
        }
      }
    }
    return null;
  }

  private record Harvest(MobRef servant, BlockRef crop) {
  }

  private record Crew(List<Harvest> harvests) {
  }

  @ConfigDescription("Idle servants on farmland divide the work, harvesting and replanting separate ripe crops within 6 to 12 blocks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around a servant it reaches for crops at levels 1, 2 and 3.", impact = "Higher values tend more of the field.")
    double[] reachByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Most servants that harvest in one pulse.", impact = "Lower values cap the work each pulse.")
    int maxServants = 4;
    @ConfigDoc(value = "Ticks the ability stays active after it fires before its cue may play again.", impact = "Higher values play the cue less often.")
    int windowTicks = 200;
  }
}
