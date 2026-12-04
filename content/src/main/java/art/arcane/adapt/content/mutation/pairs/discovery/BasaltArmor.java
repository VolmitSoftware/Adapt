package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArmor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Set;

/**
 * Discovery leading Nether, second ability: World Armor counts basalt, blackstone and nether bricks as extra hard
 * rock, so fortress halls and basalt deltas armor you more. World Armor already weighs them close to deepslate, so the
 * level's share of deepslate's weight comes on top of their own.
 */
public final class BasaltArmor extends WorldArmorBonus<BasaltArmor.Config> {
  private static final Set<Id> NETHER_ROCK = Set.of(Id.minecraft("basalt"), Id.minecraft("polished_basalt"),
      Id.minecraft("smooth_basalt"), Id.minecraft("blackstone"), Id.minecraft("polished_blackstone"),
      Id.minecraft("polished_blackstone_bricks"), Id.minecraft("cracked_polished_blackstone_bricks"),
      Id.minecraft("chiseled_polished_blackstone"), Id.minecraft("gilded_blackstone"), Id.minecraft("nether_bricks"),
      Id.minecraft("cracked_nether_bricks"), Id.minecraft("chiseled_nether_bricks"), Id.minecraft("red_nether_bricks"));
  private static final Id DEEPSLATE = Id.minecraft("deepslate");

  public BasaltArmor(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("basalt"));
    requires(DiscoveryArmor.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(share(level), 0), 1);
  }

  @Override
  protected Rgb moteTint() {
    return new Rgb(73, 70, 78);
  }

  @Override
  protected double bonus(PlayerRef player, int level) {
    DiscoveryArmor armor = PairAbility.owned(DiscoveryArmor.ID, DiscoveryArmor.class);
    int armorLevel = armor == null ? 0 : armor.getActiveLevel(player);
    if (armorLevel <= 0) {
      return 0D;
    }
    double extra = points(DEEPSLATE) * share(level);
    return extra(player.location(), getConfig().radius, armorLevel, (Id type) -> NETHER_ROCK.contains(type) ? extra : 0D);
  }

  double share(int level) {
    return Math.max(0D, byLevel(getConfig().deepslateShareByLevel, level));
  }

  @ConfigDescription("World Armor counts basalt, blackstone and nether bricks as extra hard rock.")
  public static class Config extends WorldArmorBonus.Config {
    @ConfigDoc(value = "Extra weight of each nether rock block at levels 1, 2 and 3, as a share of deepslate's World Armor weight.", impact = "Higher values give more armor in nether rock.")
    double[] deepslateShareByLevel = {0.25D, 0.5D, 0.75D};
  }
}
