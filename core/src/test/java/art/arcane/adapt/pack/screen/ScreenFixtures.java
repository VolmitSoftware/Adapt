package art.arcane.adapt.pack.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.view.MasteryView;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.AdaptationView;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.KeptView;
import art.arcane.adapt.client.view.MutationCandidate;
import art.arcane.adapt.client.view.MutationEntry;
import art.arcane.adapt.client.view.MutationSide;
import art.arcane.adapt.client.view.MutationSpreadView;
import art.arcane.adapt.client.view.MutationWords;
import art.arcane.adapt.client.view.PlayerAccess;
import art.arcane.adapt.client.view.PlayerHeader;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.PreferenceChoiceView;
import art.arcane.adapt.client.view.PreferenceKey;
import art.arcane.adapt.client.view.PreferenceOwner;
import art.arcane.adapt.client.view.PreferenceValue;
import art.arcane.adapt.client.view.PreferenceView;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.client.view.RequirementView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;
import art.arcane.adapt.client.view.ToolView;
import art.arcane.adapt.client.view.XpGuideView;
import art.arcane.adapt.api.internal.MenuPrompts;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.util.common.misc.MenuSounds;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

/** Fixed view models for pack screen tests, and fakes for the server, the clock and prompts. */
final class ScreenFixtures {
  static final String SUPER_JUMP_USAGE = "Sneak, then jump";
  static final String LEAPS = "adapt:agility/leaps";
  static final IconRef AGILITY_ICON = new IconRef("minecraft:feather", 0, null, "adapt:gui/skill/agility");
  static final IconRef RIFT_ICON = new IconRef("minecraft:ender_pearl", 0, null, "adapt:gui/skill/rift");
  static final IconRef JUMP_ICON = new IconRef("minecraft:rabbit_foot", 3, "adapt:jump", null);
  static final IconRef WALL_ICON = new IconRef("minecraft:cobblestone_wall", 0, null, "adapt:gui/adaptation/agility-wall-jump");
  static final IconRef GATE_ICON = IconRef.item("minecraft:end_portal_frame");
  static final IconRef PLAIN = IconRef.item("minecraft:paper");

  private ScreenFixtures() {
  }

  static PreferenceView enabled() {
    return new PreferenceView("enabled", "Enabled", "ON", List.of(new PreferenceChoiceView("ON", "On", IconRef.item("minecraft:lime_dye"), 1),
        new PreferenceChoiceView("OFF", "Off", IconRef.item("minecraft:gray_dye"), 1)), true);
  }

  static PreferenceView mode() {
    return new PreferenceView("mode", "Mode", "SOFT", List.of(new PreferenceChoiceView("SOFT", "Soft", PLAIN, 1),
        new PreferenceChoiceView("HARD", "Hard", PLAIN, 2), new PreferenceChoiceView("WILD", "Wild", PLAIN, 3)), true);
  }

  static AdaptationView superJump() {
    return superJump(false);
  }

  static AdaptationView superJump(boolean permanent) {
    return new AdaptationView("adapt:agility/super_jump", "adapt:agility", "Super Jump", "Jump higher.", "", JUMP_ICON, true, 3, permanent,
        List.of(2, 3, 4), List.of(2, 3, 4), List.of(1, 0, 0), List.of(),
        List.of(List.of("+1 block"), List.of("+2 blocks"), List.of("+3 blocks")), List.of(mode()), List.of());
  }

  static AdaptationView wallJump() {
    return new AdaptationView("adapt:agility/wall_jump", "adapt:agility", "Wall Jump", "Jump off walls.", "", WALL_ICON, true, 2, false,
        List.of(5, 7), List.of(5, 7), List.of(1, 0), List.of(new RequirementView("adapt:agility/super_jump", 2)),
        List.of(List.of("+1 jump"), List.of("+2 jumps")), List.of(), List.of());
  }

  static AdaptationView gate() {
    return new AdaptationView("adapt:rift/gate", "adapt:rift", "Gate", "Open a gate.", "", GATE_ICON, true, 1, true, List.of(9), List.of(0),
        List.of(1), List.of(), List.of(List.of("One gate")), List.of(), List.of());
  }

  static CatalogIndex catalog() {
    return catalog(false);
  }

  /** The catalog, with learning Super Jump permanent when {@code permanent}. */
  static CatalogIndex catalog(boolean permanent) {
    SkillView agility = new SkillView("adapt:agility", "Agility", "Move faster.", AGILITY_ICON, 0x55FFFF, true,
        List.of(), List.of(enabled()), List.of(superJump(permanent), wallJump()));
    SkillView rift = new SkillView("adapt:rift", "Rift", "Bend space.", RIFT_ICON, 0xAA55FF, true, List.of(), List.of(enabled()),
        List.of(gate()));
    return new CatalogIndex(new CatalogView(42L, "en_US", List.of(agility, rift), List.of(), MasterworkView.NONE), Map.of("adapt:agility/wall_jump", "Walls"));
  }

  static PlayerView player(int superJump, long knowledge) {
    return player(superJump, knowledge, false);
  }

  /** {@link #player(int, long)} with debug mode on, where learning is free and never needs confirming. */
  static PlayerView debugPlayer(int superJump, long knowledge) {
    return player(superJump, knowledge, true);
  }

  private static PlayerView player(int superJump, long knowledge, boolean debug) {
    Map<String, Integer> levels = new HashMap<>();
    if (superJump > 0) {
      levels.put("adapt:agility/super_jump", superJump);
    }
    return new PlayerView(new PlayerHeader(12, 0.5D, superJump > 0 ? 1 : 0, 12, 1L),
        List.of(new SkillLineView("adapt:agility", 100D, 5, 0.25D, 50D, knowledge, MasterworkState.HIDDEN), new SkillLineView("adapt:rift", 0D, 0, 0D, 10D, 0L, MasterworkState.HIDDEN)),
        levels,
        List.of(new PreferenceValue(new PreferenceKey(PreferenceOwner.SKILL, "adapt:agility", "enabled"), "ON"),
            new PreferenceValue(new PreferenceKey(PreferenceOwner.ADAPTATION, "adapt:agility/super_jump", "mode"), "SOFT")),
        new PlayerAccess(debug, true, true, List.of("adapt:agility", "adapt:rift"),
            Map.of("adapt:agility", List.of(List.of("adapt:agility/super_jump", "adapt:agility/wall_jump")), "adapt:rift", List.of(List.of("adapt:rift/gate")))));
  }

  /** {@code catalog} with the player-wide dark mode preference the server offers. */
  static CatalogIndex withDarkMode(CatalogIndex catalog) {
    PreferenceView darkMode = new PreferenceView(PlayerView.DARK_MODE.preferenceId(), "Dark mode", PageTone.LIGHT.name(),
        List.of(new PreferenceChoiceView(PageTone.LIGHT.name(), "Light", IconRef.item("minecraft:white_stained_glass_pane"), 1),
            new PreferenceChoiceView(PageTone.DARK.name(), "Dark", IconRef.item("minecraft:black_stained_glass_pane"), 1)), true);
    CatalogView view = catalog.catalog();
    return new CatalogIndex(new CatalogView(view.revision(), view.locale(), view.skills(), List.of(darkMode), MasterworkView.NONE), catalog.shortNames());
  }

  /** {@code catalog} with masterwork at skill level {@code requiredLevel} adding {@code bonusLevels}, Agility titled Windborne. */
  static CatalogIndex withMasterwork(CatalogIndex catalog, int requiredLevel, int bonusLevels) {
    CatalogView view = catalog.catalog();
    MasterworkView masterwork = new MasterworkView(requiredLevel, bonusLevels, 20, 30,
        List.of(new MasterworkView.Entry("adapt:agility", "Windborne", "Falls never hurt")));
    return new CatalogIndex(new CatalogView(view.revision(), view.locale(), view.skills(), view.preferences(), masterwork), catalog.shortNames());
  }

  /** {@code catalog} with Agility's two adaptations in the Mastery Leaps and the capstone Falls heal. */
  static CatalogIndex withLeaps(CatalogIndex catalog) {
    return withLeaps(catalog, "");
  }

  /** {@link #withLeaps(CatalogIndex)} with Leaps' own menu under {@code menu}, or none for an empty label. */
  static CatalogIndex withLeaps(CatalogIndex catalog, String menu) {
    CatalogView view = catalog.catalog();
    List<SkillView> skills = new ArrayList<>();
    for (SkillView skill : view.skills()) {
      skills.add(skill.id().equals("adapt:agility") ? new SkillView(skill.id(), skill.name(), skill.description(), skill.icon(), skill.color(),
          skill.enabled(), skill.rowGroups(), skill.preferences(), skill.adaptations(), List.of(leaps(menu))) : skill);
    }
    List<MasterworkView.Entry> entries = new ArrayList<>();
    for (MasterworkView.Entry entry : view.masterwork().skills()) {
      entries.add(entry.skillId().equals("adapt:agility")
          ? new MasterworkView.Entry(entry.skillId(), entry.title(), entry.perk(), entry.gains(), "Falls heal") : entry);
    }
    MasterworkView masterwork = new MasterworkView(view.masterwork().requiredLevel(), view.masterwork().bonusLevels(),
        view.masterwork().masteryCost(), view.masterwork().capstoneCost(), entries);
    return new CatalogIndex(new CatalogView(view.revision(), view.locale(), skills, view.preferences(), masterwork), catalog.shortNames());
  }

  /** The Mastery Leaps: Super Jump and Wall Jump. */
  static MasteryView leaps() {
    return leaps("");
  }

  /** The Mastery Leaps whose own menu opens under {@code menu}, or none for an empty label. */
  static MasteryView leaps(String menu) {
    return new MasteryView(LEAPS, "Leaps", JUMP_ICON, List.of("adapt:agility/super_jump", "adapt:agility/wall_jump"), "Soft landings",
        menu);
  }

  /** {@code player} holding the Mastery Leaps. */
  static PlayerView leaping(PlayerView player) {
    return new PlayerView(player.header(), player.skills(), player.adaptationLevels(), player.preferences(), player.access(),
        List.of(LEAPS), player.capstones());
  }

  /** {@code player} with Agility at masterwork state {@code state}. */
  static PlayerView masterwork(PlayerView player, MasterworkState state) {
    List<SkillLineView> lines = new ArrayList<>();
    for (SkillLineView line : player.skills()) {
      lines.add(line.skillId().equals("adapt:agility")
          ? new SkillLineView(line.skillId(), line.xp(), line.level(), line.progress(), line.xpToNext(), line.knowledge(), state) : line);
    }
    return new PlayerView(player.header(), lines, player.adaptationLevels(), player.preferences(), player.access(), player.masteries(),
        player.capstones());
  }

  /** {@code player} reading on dark paper. */
  static PlayerView dark(PlayerView player) {
    List<PreferenceValue> preferences = new ArrayList<>(player.preferences());
    preferences.add(new PreferenceValue(PlayerView.DARK_MODE, PageTone.DARK.name()));
    return new PlayerView(player.header(), player.skills(), player.adaptationLevels(), preferences, player.access(), player.masteries(),
        player.capstones());
  }

  static List<RecipeView> recipes() {
    RecipeView.Item stick = new RecipeView.Item(IconRef.item("minecraft:stick"), "", "item.minecraft.stick", 1, List.of());
    RecipeView.Item feather = new RecipeView.Item(IconRef.item("minecraft:feather"), "", "item.minecraft.feather", 2, List.of());
    RecipeView.Item boots = new RecipeView.Item(IconRef.item("minecraft:leather_boots"), "Springs", "", 1, List.of());
    RecipeView.Item pads = new RecipeView.Item(IconRef.item("minecraft:rabbit_hide"), "Pads", "", 3, List.of());
    return List.of(
        new RecipeView("adapt:agility/super_jump", RecipeView.Kind.SHAPED, 1, "springs", 2,
            List.of(stick, RecipeView.Item.NONE, feather, stick), boots),
        new RecipeView("adapt:agility/super_jump", RecipeView.Kind.SHAPELESS, 2, "springs", 0, List.of(feather, feather), boots),
        new RecipeView("adapt:agility/super_jump", RecipeView.Kind.SHAPELESS, 3, "", 0, List.of(feather), pads));
  }

  static final MutationWords WORDS = new MutationWords("Mutate", "Lead", "Partner", "Gains", "Loses", "Hold to mutate",
      "This cannot be undone", "Swap lead", "Level {level}");
  static final String SUMMARY = "Level 4 · 3 knowledge";
  /** The name of the skill the Agility spread mutates into. */
  static final String RESULT = "Blink Runner";

  static MutationSpreadView spread(String partner) {
    return spread(partner, WORDS, SUMMARY);
  }

  /** The Agility spread with {@code partner}, or alone for an empty one, in {@code words} under {@code summary}. */
  static MutationSpreadView spread(String partner, MutationWords words, String summary) {
    MutationEntry gain = new MutationEntry("adapt:agility/upgrade/blink_jump", JUMP_ICON, "Blink Jump",
        "Sneak and jump to blink forward through space, passing through thin walls. Each blink costs one ender pearl and has a cooldown.\n13 knowledge", 0);
    MutationEntry lost = new MutationEntry("adapt:agility/super_jump", JUMP_ICON, "Super Jump I", "", 1);
    MutationSide lead = new MutationSide("adapt:agility", 5, List.of(gain), List.of(), List.of(), List.of(lost), "");
    MutationSide side = partner.isEmpty() ? MutationSide.NONE : new MutationSide(partner, 4, List.of(), List.of(), List.of(),
        List.of(), "1 Rift level");
    return new MutationSpreadView("adapt:agility", partner, partner.isEmpty() ? "" : RESULT,
        partner.isEmpty() ? "" : summary, partner.isEmpty() ? List.of() : List.of(gain), lead, side,
        List.of(new MutationCandidate("adapt:rift", 4, MutationCandidate.State.ELIGIBLE, ""),
            new MutationCandidate("adapt:agility", 5, MutationCandidate.State.ALREADY_MUTATED, "Already mutated")),
        words, "");
  }

  /** The server stand-in: fixed views that a test can swap, and every action recorded. */
  static final class Server implements PackViews, PackActions {
    CatalogIndex catalog = ScreenFixtures.catalog();
    PlayerView player = ScreenFixtures.player(1, 3L);
    long fingerprint = 1L;
    boolean mutateOffered = true;
    boolean inactive = true;
    boolean unmutateOffered;
    boolean unmasterworkOffered;
    List<KeptView> kept = List.of();
    Map<String, List<String>> owners = Map.of();
    Map<String, List<String>> labels = Map.of();
    List<ToolView> tools = List.of();
    List<RecipeView> recipes = ScreenFixtures.recipes();
    Map<String, GuideView> guides = Map.of();
    MutationWords words = WORDS;
    String summary = SUMMARY;
    final List<String> calls = new ArrayList<>();
    final List<Route> routes = new ArrayList<>();
    PackScreens screens;
    Outcome outcome = new Outcome(true, "Done");
    /** What a masterwork answers; null as for a viewer who may not masterwork. */
    Masterwork masterwork = new Masterwork(true, "Agility masterworked");
    /** What a learn does to the stored player before it answers, given the level learned to. */
    IntConsumer onLearn = (int level) -> { };

    @Override
    public CatalogIndex catalog(PlayerRef viewer) {
      return catalog;
    }

    @Override
    public PlayerView player(PlayerRef viewer) {
      return player;
    }

    @Override
    public long fingerprint(PlayerRef viewer) {
      return fingerprint;
    }

    @Override
    public List<RecipeView> recipes(PlayerRef viewer, String adaptationId) {
      return recipes.stream().filter((RecipeView recipe) -> recipe.adaptationId().equals(adaptationId)).toList();
    }

    @Override
    public String usage(PlayerRef viewer, String adaptationId) {
      return adaptationId.equals("adapt:agility/super_jump") ? SUPER_JUMP_USAGE : "";
    }

    @Override
    public XpGuideView guide(PlayerRef viewer, String skillId) {
      return new XpGuideView(skillId, List.of(), List.of(new XpGuideView.Section(skillId, "Earn XP", List.of("Sprint", "Jump"))));
    }

    @Override
    public GuideView skillGuide(PlayerRef viewer, String skillId) {
      return guides.get(skillId);
    }

    @Override
    public List<KeptView> kept(PlayerRef viewer) {
      return kept;
    }

    @Override
    public List<String> groupLabels(PlayerRef viewer, String skillId) {
      return labels.getOrDefault(skillId, List.of());
    }

    @Override
    public List<String> groupOwners(PlayerRef viewer, String skillId) {
      return owners.getOrDefault(skillId, List.of());
    }

    @Override
    public List<ToolView> tools(PlayerRef viewer) {
      return tools;
    }

    @Override
    public boolean inactiveSkills(PlayerRef viewer) {
      return inactive;
    }

    @Override
    public boolean mutateOffered(PlayerRef viewer, String skillId) {
      return mutateOffered;
    }

    @Override
    public boolean unmutateOffered(PlayerRef viewer, String skillId) {
      return unmutateOffered;
    }

    @Override
    public boolean unmasterworkOffered(PlayerRef viewer, String skillId) {
      return unmasterworkOffered;
    }

    @Override
    public List<String> mutationLeads(PlayerRef viewer) {
      return List.of("adapt:agility");
    }

    @Override
    public MutationSpreadView spread(PlayerRef viewer, String lead, String partner) {
      calls.add("spread " + lead + " " + partner);
      return lead.equals("adapt:agility") ? ScreenFixtures.spread(partner, words, summary) : null;
    }

    @Override
    public Outcome learn(PlayerRef viewer, String adaptationId, int level) {
      calls.add("learn " + adaptationId + " " + level);
      onLearn.accept(level);
      fingerprint++;
      return outcome;
    }

    @Override
    public Outcome unlearn(PlayerRef viewer, String adaptationId, int level) {
      calls.add("unlearn " + adaptationId + " " + level);
      return outcome;
    }

    @Override
    public boolean setPreference(PlayerRef viewer, PreferenceOwner owner, String ownerId, String preferenceId, String value) {
      calls.add("set " + owner + " " + ownerId + " " + preferenceId + " " + value);
      return true;
    }

    @Override
    public boolean resetPreference(PlayerRef viewer, PreferenceOwner owner, String ownerId) {
      calls.add("reset " + owner + " " + ownerId);
      return true;
    }

    @Override
    public Mutation mutate(PlayerRef viewer, String lead, String partner) {
      calls.add("mutate " + lead + " " + partner);
      return new Mutation(false, "Not now", ScreenFixtures.spread(partner, words, summary));
    }

    @Override
    public String unmutate(PlayerRef viewer, String skillId) {
      calls.add("unmutate " + skillId);
      return "Undone";
    }

    @Override
    public String unmasterwork(PlayerRef viewer, String skillId) {
      calls.add("unmasterwork " + skillId);
      return "Undone";
    }

    @Override
    public boolean buyMastery(PlayerRef viewer, String skillId, String masteryId) {
      calls.add("buyMastery " + skillId + " " + masteryId);
      fingerprint++;
      return true;
    }

    @Override
    public boolean openMasteryMenu(PlayerRef viewer, String skillId, String masteryId) {
      calls.add("openMasteryMenu " + skillId + " " + masteryId);
      return true;
    }

    @Override
    public Masterwork masterwork(PlayerRef viewer, String skillId) {
      calls.add("masterwork " + skillId);
      fingerprint++;
      return masterwork;
    }

    @Override
    public void open(PlayerRef viewer, Route route) {
      routes.add(route);
      switch (route) {
        case Route.Skills ignored -> screens.openSkills(viewer);
        case Route.Skill skill -> screens.openSkill(viewer, skill.skillId());
        case Route.Adaptation adaptation -> screens.openAdaptation(viewer, adaptation.adaptationId());
        case Route.Mutate mutate -> screens.openMutate(viewer, mutate.skillId());
        case Route.MutateLeads ignored -> screens.openMutateLeads(viewer);
        case Route.Masterwork masterwork -> screens.openMasterwork(viewer, masterwork.skillId());
        case Route.Guide ignored -> {
        }
      }
    }
  }

  /** The menu sounds played, in order. */
  static final class Speaker implements PackScreens.Speaker {
    final List<MenuSounds.Action> heard = new ArrayList<>();

    @Override
    public void play(PlayerRef viewer, MenuSounds.Action action) {
      heard.add(action);
    }
  }

  /** A clock the test moves by hand; delayed tasks wait in a queue until {@link #run}. */
  static final class Clock implements PackClock {
    long now = 1_000L;
    final List<Runnable> later = new ArrayList<>();

    @Override
    public long now() {
      return now;
    }

    @Override
    public void later(PlayerRef viewer, int ticks, Runnable task) {
      later.add(task);
    }

    void run() {
      List<Runnable> due = new ArrayList<>(later);
      later.clear();
      due.forEach(Runnable::run);
    }
  }

  /** Prompts answered with a fixed text, or cancelled when it is null. */
  static final class Prompts implements MenuPrompts {
    String answer;
    final List<String> asked = new ArrayList<>();

    @Override
    public boolean available(PlayerRef viewer) {
      return true;
    }

    @Override
    public void text(PlayerRef viewer, String title, String current, int maxLength, Consumer<String> answered,
                     Runnable cancelled) {
      asked.add(title);
      if (answer == null) {
        cancelled.run();
      } else {
        answered.accept(answer);
      }
    }

    @Override
    public void number(PlayerRef viewer, String title, double current, Double min, Double max, Double step,
                       DoubleConsumer answered, Runnable cancelled) {
      cancelled.run();
    }

    @Override
    public void choice(PlayerRef viewer, String title, List<String> options, int current, IntConsumer answered,
                       Runnable cancelled) {
      cancelled.run();
    }
  }
}
