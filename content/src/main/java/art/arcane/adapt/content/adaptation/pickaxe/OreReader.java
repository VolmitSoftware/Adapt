package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Quarry Sense, Glow Miner, Trophy Polish and Pickaxe Silk-Spawner: after a scan, Glow Miner's range is
 * multiplied for a while.
 */
public final class OreReader {
  public static final Id ID = Id.adapt("pickaxes/ore_reader");
  public static final List<Id> MEMBERS = List.of(PickaxeQuarrySense.ID, PickaxeGlowMiner.ID, PickaxeGemPolish.ID,
      PickaxeSilkSpawner.ID);

  private OreReader() {
  }

  /** Widens Glow Miner for {@code player} after a Quarry Sense scan of {@code sense}. */
  static void scanned(PickaxeQuarrySense sense, PlayerRef player) {
    if (sense.mastery(player, ID) && sense.getSkill() instanceof SkillPickaxes pickaxes
        && AdaptApi.content().adaptation(PickaxeGlowMiner.ID).orElse(null) instanceof PickaxeGlowMiner miner) {
      miner.read(player, System.currentTimeMillis() + pickaxes.oreReaderGlowMillis());
    }
  }
}
