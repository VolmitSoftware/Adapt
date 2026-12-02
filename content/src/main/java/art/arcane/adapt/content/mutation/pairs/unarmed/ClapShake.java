package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/** Unarmed leading Axes, third ability: a Shockwave Clap into leaves strips them in its cone as Leaf Miner does. */
public final class ClapShake extends ClapAbility<ClapShake.Config> {
  public ClapShake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_leaves"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().leavesByLevel, level), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<BlockRef> leaves = leaves(player, byLevel(getConfig().leavesByLevel, use.level()));
    if (leaves.isEmpty()) {
      return Outcome.MISSED;
    }
    if (!UnarmedFx.breakWave(player, leaves, (BlockRef leaf) -> leaf.breakNaturally(AdaptApi.platform().host().items().empty()))) {
      for (BlockRef leaf : leaves) {
        leaf.breakNaturally(AdaptApi.platform().host().items().empty());
      }
    }
    release(player, 0D);
    return Outcome.INSTANT;
  }

  /** Natural leaves in the clap's cone, nearest first, at most {@code most}. */
  private List<BlockRef> leaves(PlayerRef player, int most) {
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction().normalize();
    int reach = (int) Math.ceil(getConfig().leafReach);
    List<BlockRef> found = new ArrayList<>(most);
    for (int distance = 1; distance <= reach && found.size() < most; distance++) {
      for (int dx = -distance; dx <= distance && found.size() < most; dx++) {
        for (int dy = -distance; dy <= distance && found.size() < most; dy++) {
          for (int dz = -distance; dz <= distance && found.size() < most; dz++) {
            if (Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) != distance) {
              continue;
            }
            Vec3 to = new Vec3(dx, dy, dz);
            if (look.dot(to.normalize()) < getConfig().coneDot) {
              continue;
            }
            BlockRef block = eye.world().blockAt(eye.blockX() + dx, eye.blockY() + dy, eye.blockZ() + dz);
            if (ItemKinds.isLeaves(block.type()) && !Mutations.farmed(block) && canBlockBreak(player, block.location())) {
              found.add(block);
            }
          }
        }
      }
    }
    return found;
  }

  @ConfigDescription("A Shockwave Clap into leaves strips them in its cone, dropping what they hold.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Leaves one clap strips at levels 1, 2 and 3.", impact = "Higher values clear more canopy.")
    int[] leavesByLevel = {8, 16, 24};
    @ConfigDoc(value = "Blocks from your eyes the clap strips leaves.", impact = "Higher values reach farther into the canopy.")
    double leafReach = 5D;
  }
}
