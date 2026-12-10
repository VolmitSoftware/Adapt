package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.player.SkillProgress;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The Mastery of Experimental Unity, Polymath, Relic Appraiser and Archaeologist: the player picks skills, one per
 * Unity preference, that Unity never feeds; its XP goes to the rest.
 */
public final class Scholar {
  public static final Id ID = Id.adapt("discovery/scholar");
  public static final List<Id> MEMBERS = List.of(DiscoveryUnity.ID, DiscoveryPolymath.ID, DiscoveryRelicAppraiser.ID,
      DiscoveryArchaeologist.ID);
  static final List<PlayerPreference<Skip>> SKIPS = skips(5);

  private Scholar() {
  }

  /** The skills Unity may feed: all of {@code skills}, less the first {@code picks} Scholar picks while the Mastery is owned. */
  static List<SkillProgress> fed(DiscoveryUnity unity, PlayerRef player, List<SkillProgress> skills, int picks) {
    if (!unity.mastery(player, ID)) {
      return skills;
    }
    Set<Id> skipped = new HashSet<>();
    for (PlayerPreference<Skip> pick : SKIPS.subList(0, Math.max(0, Math.min(picks, SKIPS.size())))) {
      Skip skip = unity.preference(player, pick);
      if (skip != Skip.NONE) {
        skipped.add(skip.skill());
      }
    }
    List<SkillProgress> fed = new ArrayList<>(skills.size());
    for (SkillProgress skill : skills) {
      if (!skipped.contains(skill.skill())) {
        fed.add(skill);
      }
    }
    return fed;
  }

  private static List<PlayerPreference<Skip>> skips(int count) {
    List<PlayerPreference.Choice<Skip>> choices = new ArrayList<>();
    choices.add(new PlayerPreference.Choice<>(Skip.NONE, Text.key("adapt.discovery.preferences.reserve_none"),
        Id.minecraft("glass_bottle"), 1));
    for (Skip skip : Skip.values()) {
      if (skip != Skip.NONE) {
        choices.add(new PlayerPreference.Choice<>(skip, Text.key("adapt.skill." + skip.skill().path() + ".name"),
            Id.minecraft("book"), 1));
      }
    }
    List<PlayerPreference<Skip>> skips = new ArrayList<>(count);
    for (int i = 1; i <= count; i++) {
      skips.add(PlayerPreference.of("scholar-skip-" + i, Skip.class, Skip.NONE, choices)
          .labelled(Text.key("adapt.skill.discovery.scholar_skip").with("n", i)));
    }
    return List.copyOf(skips);
  }

  /** A skill Scholar can keep Unity from feeding. */
  enum Skip {
    NONE, AGILITY, ARCHITECT, AXES, BLOCKING, BREWING, CHRONOS, CRAFTING, DISCOVERY, ENCHANTING, EXCAVATION, GOLEMANCY,
    HERBALISM, HUNTER, KINETICS, NETHER, PICKAXE, RANGED, RIFT, SEABORNE, STEALTH, SWORDS, TAMING, TRAGOUL, UNARMED;

    Id skill() {
      return Id.adapt(name().toLowerCase(Locale.ROOT));
    }
  }
}
