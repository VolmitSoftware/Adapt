package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.player.SkillProgress;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.menu.MenuEntry;
import art.arcane.adapt.content.menu.MenuSheet;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.SoundCategory;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuHint;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * The Mastery of Experimental Unity, Polymath, Relic Appraiser and Archaeologist: the player picks skills in its own
 * menu that Unity never feeds; its XP goes to the rest. Each pick is saved as Unity's {@code scholar-skip-<n>} choice.
 */
public final class Scholar {
  public static final Id ID = Id.adapt("discovery/scholar");
  public static final List<Id> MEMBERS = List.of(DiscoveryUnity.ID, DiscoveryPolymath.ID, DiscoveryRelicAppraiser.ID,
      DiscoveryArchaeologist.ID);
  static final int MOST = 5;
  private static final String SLOT = "scholar-skip-";
  private static final Id HEADER = Id.minecraft("enchanted_book");
  private static final Id NETHER_WART = Id.minecraft("nether_wart");

  private Scholar() {
  }

  /** The text of the button on Scholar's card that opens the picker. */
  public static Text menuLabel() {
    return Text.key("adapt.skill.discovery.scholar.open");
  }

  /** The skills Unity may feed: all of {@code skills}, less the ones picked in the first {@code picks} slots while the Mastery is owned. */
  static List<SkillProgress> fed(DiscoveryUnity unity, PlayerRef player, List<SkillProgress> skills, int picks) {
    PlayerProfile profile = unity.getPlayer(player);
    if (profile == null || !unity.mastery(player, ID)) {
      return skills;
    }
    Set<Id> skipped = new HashSet<>(picked(profile, Math.max(0, Math.min(MOST, picks))).values());
    List<SkillProgress> fed = new ArrayList<>(skills.size());
    for (SkillProgress skill : skills) {
      if (!skipped.contains(skill.skill())) {
        fed.add(skill);
      }
    }
    return fed;
  }

  /** Opens the picker for a player who bought Scholar; false for anyone else. */
  public static boolean open(DiscoveryUnity unity, PlayerRef player) {
    if (!unity.mastery(player, ID) || unity.getPlayer(player) == null) {
      return false;
    }
    AdaptApi.platform().menus().open(player, menu(unity, player));
    return true;
  }

  /**
   * A grid of every skill Scholar can skip under a header counting the picks; a picked skill is switched on and
   * glints. With every slot taken the rest read Full and refuse a pick.
   */
  static ChestMenu menu(DiscoveryUnity unity, PlayerRef player) {
    PlayerProfile profile = unity.getPlayer(player);
    int most = most(unity);
    Map<Integer, Id> picked = profile == null ? Map.of() : picked(profile, most);
    boolean full = picked.size() >= most;
    List<Skill<?>> skills = skills();
    int skillRows = Math.max(1, (skills.size() + MenuSheet.WIDTH - 1) / MenuSheet.WIDTH);
    String title = Text.key("adapt.skill.discovery.mastery.scholar").resolve();
    String count = picked.size() + "/" + most;
    String skipped = Text.key("adapt.skill.discovery.scholar.skipped").resolve();
    String fullLabel = Text.key("adapt.skill.discovery.scholar.full").resolve();
    MenuSheet sheet = MenuSheet.plain(1 + skillRows).layout(MenuLayout.GRID).theme(SkillDiscovery.ID)
        .title(title);
    sheet.set(0, 0, MenuEntry.of(HEADER).name(title + " " + count).nativeName(title)
        .value(count).role(MenuRole.HEADER));
    for (int index = 0; index < skills.size(); index++) {
      Skill<?> skill = skills.get(index);
      boolean chosen = picked.containsValue(skill.getId());
      // The Nether Star has intrinsic glint that older clients cannot suppress.
      Id icon = skill.getId().equals(SkillNether.ID) ? NETHER_WART : skill.getIcon().item();
      MenuEntry entry = MenuEntry.of(icon).name(skill.getDisplayName()).glint(chosen)
          .hint(MenuHint.toggle(chosen))
          .on(ClickKind.LEFT, (MenuClick click) -> toggle(unity, click, skill.getId()));
      if (chosen) {
        entry.role(MenuRole.SETTING).lore(skipped).value(skipped)
            .label(ClickKind.LEFT, Text.key("adapt.skill.discovery.scholar.feed").resolve());
      } else if (full) {
        entry.role(MenuRole.INFO).lore(fullLabel).value(fullLabel);
      } else {
        entry.role(MenuRole.SETTING).label(ClickKind.LEFT, Text.key("adapt.skill.discovery.scholar.skip").resolve());
      }
      int row = index / MenuSheet.WIDTH;
      int inRow = Math.min(MenuSheet.WIDTH, skills.size() - (row * MenuSheet.WIDTH));
      sheet.set(MenuSheet.centeredPosition(index % MenuSheet.WIDTH, inRow), row + 1, entry);
    }
    return sheet.build();
  }

  private static void toggle(DiscoveryUnity unity, MenuClick click, Id skill) {
    PlayerRef player = click.viewer();
    PlayerProfile profile = unity.getPlayer(player);
    MenuSession session = click.session();
    if (profile == null || !unity.mastery(player, ID)) {
      if (session != null && session.isOpen()) {
        session.close();
      }
      return;
    }
    int most = most(unity);
    Map<Integer, Id> picked = picked(profile, most);
    Integer held = slotOf(picked, skill);
    boolean changed = true;
    if (held != null) {
      profile.preferences().store(DiscoveryUnity.ID, SLOT + held, null);
    } else {
      Integer free = freeSlot(picked, most);
      if (free == null) {
        changed = false;
      } else {
        profile.preferences().store(DiscoveryUnity.ID, SLOT + free, skip(skill));
      }
    }
    Id sound = changed ? Sounds.UI_BUTTON_CLICK : Sounds.BLOCK_NOTE_BLOCK_BASS;
    float pitch = changed ? 1.2F : 0.7F;
    Presentation.run("scholar pick", () -> player.playSound(player.location(), sound, SoundCategory.MASTER, 0.7F, pitch));
    if (session != null && session.isOpen()) {
      session.update(menu(unity, player));
    }
  }

  /** The picked skills by slot, 1 to {@code most}; a slot saved as NONE or as a skill Scholar cannot skip is free. */
  private static Map<Integer, Id> picked(PlayerProfile profile, int most) {
    Map<Integer, Id> picked = new TreeMap<>();
    for (int slot = 1; slot <= most; slot++) {
      Optional<String> saved = profile.preferences().saved(DiscoveryUnity.ID, SLOT + slot);
      Skip skip = saved.map(Skip::parse).orElse(Skip.NONE);
      if (skip != Skip.NONE && !picked.containsValue(skip.skill())) {
        picked.put(slot, skip.skill());
      }
    }
    return picked;
  }

  private static @Nullable Integer slotOf(Map<Integer, Id> picked, Id skill) {
    for (Map.Entry<Integer, Id> entry : picked.entrySet()) {
      if (entry.getValue().equals(skill)) {
        return entry.getKey();
      }
    }
    return null;
  }

  private static @Nullable Integer freeSlot(Map<Integer, Id> picked, int most) {
    for (int slot = 1; slot <= most; slot++) {
      if (!picked.containsKey(slot)) {
        return slot;
      }
    }
    return null;
  }

  private static int most(DiscoveryUnity unity) {
    return Math.max(0, Math.min(MOST, unity.getConfig().scholarPicks));
  }

  /** Every registered skill Scholar can skip, in name order of their ids. */
  private static List<Skill<?>> skills() {
    Map<Skip, Skill<?>> bySkip = new EnumMap<>(Skip.class);
    for (Skill<?> skill : AdaptApi.content().skills()) {
      Skip skip = Skip.parse(skill.getId().path().toUpperCase(Locale.ROOT));
      if (skip != Skip.NONE && Id.adapt(skill.getId().path()).equals(skill.getId())) {
        bySkip.put(skip, skill);
      }
    }
    return List.copyOf(bySkip.values());
  }

  private static String skip(Id skill) {
    return skill.path().toUpperCase(Locale.ROOT);
  }

  /** A skill Scholar can keep Unity from feeding, by the name its slot saves. */
  enum Skip {
    NONE, AGILITY, ARCHITECT, AXES, BLOCKING, BREWING, CHRONOS, CRAFTING, DISCOVERY, ENCHANTING, EXCAVATION, GOLEMANCY,
    HERBALISM, HUNTER, KINETICS, NETHER, PICKAXE, RANGED, RIFT, SEABORNE, STEALTH, SWORDS, TAMING, TRAGOUL, UNARMED;

    Id skill() {
      return Id.adapt(name().toLowerCase(Locale.ROOT));
    }

    static Skip parse(String name) {
      for (Skip skip : values()) {
        if (skip.name().equals(name)) {
          return skip;
        }
      }
      return NONE;
    }
  }
}
