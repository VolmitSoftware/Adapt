package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.preference.PreferenceToggleGroup;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

public final class HerbalismGrowables {
  /** Blocks whose age limits height, branching or decay instead of counting growth toward a harvest. */
  private static final Set<Id> AGE_NOT_RIPENESS = Set.of(Id.minecraft("kelp"), Id.minecraft("twisting_vines"),
      Id.minecraft("weeping_vines"), Id.minecraft("cave_vines"), Id.minecraft("chorus_flower"), Id.minecraft("fire"),
      Id.minecraft("frosted_ice"), Id.minecraft("brittle_ice"), Id.minecraft("sugar_cane"), Id.minecraft("cactus"),
      Id.minecraft("bamboo"));
  private static final Map<Id, Growable> BY_BLOCK = byBlock();
  private static final Id NETHER_WART = Id.minecraft("nether_wart");
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final Set<Id> STEMS = Set.of(Id.minecraft("melon_stem"), Id.minecraft("pumpkin_stem"));

  private HerbalismGrowables() {
  }

  static PreferenceToggleGroup group(String id, Text label, Id icon) {
    List<PreferenceToggleGroup.Entry> entries = new ArrayList<>(Growable.values().length);
    for (Growable growable : Growable.values()) {
      entries.add(new PreferenceToggleGroup.Entry(growable.preference(), growable.icon()));
    }
    return new PreferenceToggleGroup(id, label, icon, entries);
  }

  static Growable of(Id block) {
    return BY_BLOCK.getOrDefault(block, Growable.OTHER);
  }

  /** Whether the block is a crop or plant the growth adaptations know. */
  public static boolean isCrop(Id block) {
    return BY_BLOCK.containsKey(block);
  }

  /**
   * Whether the block's age counts its growth stages, so a higher age is a riper crop. Column plants, vine heads,
   * chorus flowers, fire and ice use age to track height, branching or decay.
   */
  public static boolean ageIsRipeness(Id block) {
    return !AGE_NOT_RIPENESS.contains(block);
  }

  /** Whether the item is the produce of a known crop, such as wheat, a carrot or a melon slice. */
  public static boolean isProduce(Id item) {
    for (Growable growable : Growable.values()) {
      if (growable != Growable.OTHER && growable.icon().equals(item)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Advances a crop on farmland, or nether wart, by up to {@code stages} where {@code owner} lets the player grow it,
   * and records it as grown by Adapt. Where blocks take extra random ticks it grows by its own rules, so a ripe stem
   * fruits; elsewhere its age is written and a ripe crop stays as it is. True when it grew.
   */
  public static boolean advance(Adaptation<?> owner, PlayerRef player, BlockRef crop, int stages) {
    Id type = crop.type();
    BlockStateRef state = crop.state();
    boolean planted = type.equals(NETHER_WART) || crop.relative(0, -1, 0).type().equals(FARMLAND);
    if (stages <= 0 || !planted || state.age() < 0 || !ageIsRipeness(type)
        || !HerbalismGrowthPulses.mayGrow(owner, player, crop)) {
      return false;
    }
    if (HerbalismFidelity.realGrowth()) {
      if (!STEMS.contains(type) && state.age() >= state.maxAge()) {
        return false;
      }
      if (!HerbalismFidelity.grow(crop, stages)) {
        return false;
      }
      XpProvenance.recordBonemeal(crop);
      HerbalismGrowthAura.growFx(owner, player, crop, false);
      return true;
    }
    if (state.age() >= state.maxAge()) {
      return false;
    }
    int age = Math.min(state.maxAge(), state.age() + stages);
    crop.setState(state.with("age", Integer.toString(age)), true);
    XpProvenance.recordBonemeal(crop);
    HerbalismGrowthAura.growFx(owner, player, crop, age >= state.maxAge());
    return true;
  }

  static boolean blocked(PlayerPreference<?> preference, Predicate<Id> blacklisted) {
    for (Growable growable : Growable.values()) {
      if (growable.preference() == preference) {
        return blocked(growable, blacklisted);
      }
    }
    return false;
  }

  static boolean blocked(Growable growable, Predicate<Id> blacklisted) {
    if (growable.blocks().isEmpty()) {
      return false;
    }
    for (Id block : growable.blocks()) {
      if (!blacklisted.test(block)) {
        return false;
      }
    }
    return true;
  }

  private static Map<Id, Growable> byBlock() {
    Map<Id, Growable> blocks = new HashMap<>();
    for (Growable growable : Growable.values()) {
      for (Id block : growable.blocks()) {
        blocks.put(block, growable);
      }
    }
    return Collections.unmodifiableMap(blocks);
  }

  enum Growable {
    WHEAT("wheat", Text.key("adapt.herbalism.preferences.growable.wheat"), Id.minecraft("wheat"), Id.minecraft("wheat")),
    CARROTS("carrots", Text.key("adapt.herbalism.preferences.growable.carrots"), Id.minecraft("carrot"), Id.minecraft("carrots")),
    POTATOES("potatoes", Text.key("adapt.herbalism.preferences.growable.potatoes"), Id.minecraft("potato"), Id.minecraft("potatoes")),
    BEETROOTS("beetroots", Text.key("adapt.herbalism.preferences.growable.beetroots"), Id.minecraft("beetroot"), Id.minecraft("beetroots")),
    MELONS("melons", Text.key("adapt.herbalism.preferences.growable.melons"), Id.minecraft("melon_slice"), Id.minecraft("melon_stem")),
    PUMPKINS("pumpkins", Text.key("adapt.herbalism.preferences.growable.pumpkins"), Id.minecraft("pumpkin"), Id.minecraft("pumpkin_stem")),
    NETHER_WART("nether-wart", Text.key("adapt.herbalism.preferences.growable.nether-wart"), Id.minecraft("nether_wart"), Id.minecraft("nether_wart")),
    SWEET_BERRIES("sweet-berries", Text.key("adapt.herbalism.preferences.growable.sweet-berries"), Id.minecraft("sweet_berries"), Id.minecraft("sweet_berry_bush")),
    GLOW_BERRIES("glow-berries", Text.key("adapt.herbalism.preferences.growable.glow-berries"), Id.minecraft("glow_berries"), Id.minecraft("cave_vines")),
    COCOA("cocoa", Text.key("adapt.herbalism.preferences.growable.cocoa"), Id.minecraft("cocoa_beans"), Id.minecraft("cocoa")),
    TORCHFLOWERS("torchflowers", Text.key("adapt.herbalism.preferences.growable.torchflowers"), Id.minecraft("torchflower"), Id.minecraft("torchflower_crop")),
    PITCHER_PLANTS("pitcher-plants", Text.key("adapt.herbalism.preferences.growable.pitcher-plants"), Id.minecraft("pitcher_plant"), Id.minecraft("pitcher_crop")),
    SUGAR_CANE("sugar-cane", Text.key("adapt.herbalism.preferences.growable.sugar-cane"), Id.minecraft("sugar_cane"), Id.minecraft("sugar_cane")),
    CACTUS("cactus", Text.key("adapt.herbalism.preferences.growable.cactus"), Id.minecraft("cactus"), Id.minecraft("cactus")),
    BAMBOO("bamboo", Text.key("adapt.herbalism.preferences.growable.bamboo"), Id.minecraft("bamboo"), Id.minecraft("bamboo")),
    KELP("kelp", Text.key("adapt.herbalism.preferences.growable.kelp"), Id.minecraft("kelp"), Id.minecraft("kelp")),
    NETHER_VINES("nether-vines", Text.key("adapt.herbalism.preferences.growable.nether-vines"), Id.minecraft("weeping_vines"), Id.minecraft("weeping_vines"), Id.minecraft("twisting_vines")),
    CHORUS("chorus", Text.key("adapt.herbalism.preferences.growable.chorus"), Id.minecraft("chorus_flower"), Id.minecraft("chorus_flower")),
    MANGROVE_PROPAGULES("mangrove-propagules", Text.key("adapt.herbalism.preferences.growable.mangrove-propagules"), Id.minecraft("mangrove_propagule"), Id.minecraft("mangrove_propagule")),
    OTHER("other", Text.key("adapt.herbalism.preferences.growable.other"), Id.minecraft("bone_meal"));

    private final PlayerPreference<CommonPreferences.Toggle> preference;
    private final Id icon;
    private final Set<Id> blocks;

    Growable(String id, Text label, Id icon, Id... blocks) {
      preference = CommonPreferences.toggle("growable-" + id, label);
      this.icon = icon;
      this.blocks = blocks.length == 0 ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(List.of(blocks)));
    }

    PlayerPreference<CommonPreferences.Toggle> preference() {
      return preference;
    }

    Id icon() {
      return icon;
    }

    Set<Id> blocks() {
      return blocks;
    }
  }
}
