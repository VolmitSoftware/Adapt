package art.arcane.adapt.engine.gui;

import art.arcane.adapt.api.fx.MasterworkCeremony;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.service.ServiceRegistration;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.client.view.RecipeViews;
import art.arcane.adapt.content.adaptation.golemancy.GolemAnimusBinding;
import art.arcane.adapt.content.adaptation.golemancy.GolemAnglerCore;
import art.arcane.adapt.content.adaptation.golemancy.GolemBreakerCore;
import art.arcane.adapt.content.adaptation.golemancy.GolemCopperFrame;
import art.arcane.adapt.content.adaptation.golemancy.GolemFrostFrame;
import art.arcane.adapt.content.adaptation.golemancy.GolemHarvesterCore;
import art.arcane.adapt.content.adaptation.golemancy.GolemIronFrame;
import art.arcane.adapt.content.adaptation.golemancy.GolemLumberCore;
import art.arcane.adapt.content.adaptation.golemancy.GolemRancherCore;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.platform.menu.StorageView;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.engine.masterwork.MasterworkGroups;
import art.arcane.adapt.util.common.format.C;
import art.arcane.volmlib.util.format.Form;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class MasterworkGroupMenusTest {
  @TempDir
  Path data;

  private final Menus menus = new Menus();
  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Golemancer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillGolemancy.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    PlayerSkillLine line = profile.getData().getSkillLine("golemancy");
    line.setXp(XP.getXpForLevel(AdaptConfig.get().getMutations().getRequiredSkillLevel()) + 1D);
    line.settleWithoutRewards();
    line.giveKnowledge(1_000L);
    profile.getData().setRegionPowerBonus(100);
    line.setAdaptation(adaptation(GolemAnimusBinding.ID), 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theMasterworkButtonNamesTheGroupsInPlaceOfBonusLevels() {
    open();

    assertThat(joined(menus.menu.button(MasterworkGui.COLUMN)))
        .contains("Grouped: Binding, Golems, Gathering, Logistics, Command")
        .doesNotContain("Adaptations +");
  }

  @Test
  void withoutAMasterworkThePageListsEachFrame() {
    open();

    assertThat(button("Copper Frame")).isPresent();
    assertThat(button("Golems")).isEmpty();
  }

  @Test
  void aMasterworkedPageListsGroupsInPlaceOfTheirMembers() {
    masterwork();
    open();

    assertThat(button("Golems")).isPresent();
    assertThat(button("Gathering")).isPresent();
    assertThat(button("Bone Frame")).isPresent();
    assertThat(button("Guardian Core")).isPresent();
    assertThat(names()).noneMatch((String name) -> name.startsWith("Copper Frame") || name.startsWith("Harvester Core"));
  }

  @Test
  void aGroupLevelTileListsItsMembersAndCostsItsDearestMember() {
    masterwork();
    open();
    click(button("Golems").orElseThrow());

    MenuButton first = button("Golems I").orElseThrow();
    int dearest = Math.max(Math.max(adaptation(GolemFrostFrame.ID).getCostFor(1), adaptation(GolemCopperFrame.ID).getCostFor(1)),
        adaptation(GolemIronFrame.ID).getCostFor(1));
    assertThat(joined(first)).contains("Learn I for " + dearest + " knowledge")
        .contains("Frost Frame").contains("Copper Frame").contains("Iron Frame");

    click(first);

    PlayerSkillLine line = profile.getData().getSkillLine("golemancy");
    assertThat(line.getAdaptationLevel(GolemFrostFrame.ID.toString())).isEqualTo(1);
    assertThat(line.getAdaptationLevel(GolemCopperFrame.ID.toString())).isEqualTo(1);
    assertThat(line.getAdaptationLevel(GolemIronFrame.ID.toString())).isEqualTo(1);
  }

  @Test
  void aGroupsEntrySaysWhatItIsAndListsItsMembersAndItsPerk() {
    masterwork();
    open();

    assertThat(joined(button("Golems").orElseThrow()))
        .contains("The frost, copper and iron golems you bind.", "Frost Frame", "Copper Frame", "Iron Frame")
        .contains("Perk: Apex Forms: frost golems slow hostile mobs within 4 blocks");
    assertThat(joined(button("Logistics").orElseThrow())).contains("The cores for golems that collect dropped items", "Gatherer Core", "Sorter Core");
  }

  @Test
  void aGroupLevelTileShowsEachMembersLevelChangeUnderItsCostAndStopsAtAMembersMaxLevel() {
    masterwork();
    open();
    click(button("Golems").orElseThrow());
    List<Adaptation<?>> members = List.of(adaptation(GolemFrostFrame.ID), adaptation(GolemCopperFrame.ID), adaptation(GolemIronFrame.ID));
    int top = MasterworkGroups.maxLevel(members);

    assertThat(joined(button("Golems II").orElseThrow())).contains("Learn II for", "Frost Frame I \u00bb II", "Copper Frame I \u00bb II",
        "Iron Frame I \u00bb II");
    for (Adaptation<?> member : members) {
      String name = C.stripColor(member.getShortName());
      String last = joined(button("Golems " + Form.toRoman(top)).orElseThrow());
      if (member.getMaxLevel() < top) {
        assertThat(last).contains(name + " " + Form.toRoman(member.getMaxLevel())).doesNotContain(name + " " + Form.toRoman(top - 1) + " \u00bb");
      } else {
        assertThat(last).contains(name + " " + Form.toRoman(top - 1) + " \u00bb " + Form.toRoman(top));
      }
    }
  }

  @Test
  void aGroupsLevelLinesLeadEveryStatWithAMarkSoOnlyMemberNamesAreHeadings() {
    List<Adaptation<?>> members = List.of(adaptation(GolemFrostFrame.ID), adaptation(GolemCopperFrame.ID), adaptation(GolemIronFrame.ID));

    for (int level = 1; level <= MasterworkGroups.maxLevel(members); level++) {
      List<String> headings = MasterworkGroups.levelLines(members, level).stream().filter(MasterworkGroups::heading).toList();
      assertThat(headings).as("level " + level).hasSize(3);
      assertThat(headings.get(0)).startsWith("Frost Frame");
      assertThat(headings.get(2)).startsWith("Iron Frame");
    }
  }

  @Test
  void learningAGroupLevelRingsThePlayerWithItsMembersIcons() {
    List<List<Id>> rings = new ArrayList<>();
    ServiceRegistration registration = AdaptApi.services().provide("test", MasterworkCeremony.class, new MasterworkCeremony() {
      @Override
      public void play(Skill<?> skill, PlayerRef viewer) {
      }

      @Override
      public void group(Skill<?> skill, List<Id> icons, PlayerRef viewer) {
        rings.add(icons);
      }
    });
    try {
      masterwork();
      open();
      click(button("Golems").orElseThrow());

      click(button("Golems I").orElseThrow());

      assertThat(rings).containsExactly(List.of(adaptation(GolemFrostFrame.ID).getIcon().item(),
          adaptation(GolemCopperFrame.ID).getIcon().item(), adaptation(GolemIronFrame.ID).getIcon().item()));
    } finally {
      registration.withdraw();
    }
  }

  @Test
  void aLearnedGroupTileOffersTheRefundTheServerPays() {
    PlayerSkillLine line = profile.getData().getSkillLine("golemancy");
    line.setAdaptation(adaptation(GolemFrostFrame.ID), 1);
    line.setAdaptation(adaptation(GolemCopperFrame.ID), 1);
    line.setAdaptation(adaptation(GolemIronFrame.ID), 1);
    masterwork();
    int paid = adaptation(GolemFrostFrame.ID).getCostFor(1) + adaptation(GolemCopperFrame.ID).getCostFor(1)
        + adaptation(GolemIronFrame.ID).getCostFor(1);
    open();
    click(button("Golems").orElseThrow());

    MenuButton first = button("Golems I").orElseThrow();
    assertThat(joined(first)).contains("Refund " + paid + " Knowledge");
    long before = line.getKnowledge();
    click(first);

    assertThat(line.getKnowledge() - before).isEqualTo(paid);
  }

  @Test
  void aGroupWithAPermanentMemberAsksForTheSecondClickBeforeLearning() {
    ((AdaptationConfig) adaptation(GolemIronFrame.ID).getConfig()).permanent = true;
    masterwork();
    open();
    click(button("Golems").orElseThrow());

    click(button("Golems I").orElseThrow());
    PlayerSkillLine line = profile.getData().getSkillLine("golemancy");
    assertThat(line.getAdaptationLevel(GolemIronFrame.ID.toString())).isZero();
    assertThat(joined(button("Golems I").orElseThrow())).contains("Permanent").contains("Confirm learn");

    click(button("Golems I").orElseThrow());
    assertThat(line.getAdaptationLevel(GolemIronFrame.ID.toString())).isEqualTo(1);
    assertThat(line.getAdaptationLevel(GolemCopperFrame.ID.toString())).isEqualTo(1);
  }

  @Test
  void aGroupPageListsTheRecipesOfEveryMember() {
    masterwork();
    open();
    click(button("Gathering").orElseThrow());

    click(button("Recipes").orElseThrow());

    int total = 0;
    for (Id member : List.of(GolemHarvesterCore.ID, GolemLumberCore.ID, GolemBreakerCore.ID, GolemAnglerCore.ID, GolemRancherCore.ID)) {
      int recipes = RecipeViews.page(registry, player.uuid(), adaptation(member)).size();
      assertThat(recipes).as(member.toString()).isPositive();
      total += recipes;
    }
    assertThat(menus.menu.title()).isEqualTo("Recipes");
    assertThat(menus.menu.paging().total()).isEqualTo(total);
  }

  @Test
  void aGroupedAdaptationShowsNoBonusLevel() {
    Adaptation<?> iron = adaptation(GolemIronFrame.ID);
    profile.getData().getSkillLine("golemancy").setAdaptation(iron, 2);
    masterwork();

    assertThat(C.stripColor(MasterworkGui.levelLine(iron, profile.getData(), 2))).doesNotContain("+");
  }

  private void masterwork() {
    assertThat(PlayerApi.directory().require(player).masterwork(SkillGolemancy.ID).succeeded()).isTrue();
  }

  private void open() {
    ComponentHost.of(skill()).openGui(player);
    settle();
  }

  private Optional<MenuButton> button(String name) {
    return menus.menu.buttons().values().stream()
        .filter((MenuButton button) -> button.icon().name() != null && C.stripColor(button.icon().name()).trim().equals(name)
            || button.icon().name() != null && C.stripColor(button.icon().name()).trim().startsWith(name + " "))
        .findFirst();
  }

  private List<String> names() {
    return menus.menu.buttons().values().stream()
        .filter((MenuButton button) -> button.icon().name() != null)
        .map((MenuButton button) -> C.stripColor(button.icon().name()).trim()).toList();
  }

  private static String joined(MenuButton button) {
    return String.join(" ", button.icon().lore().stream().map(C::stripColor).toList());
  }

  private void click(MenuButton button) {
    int slot = menus.menu.buttons().entrySet().stream().filter((Map.Entry<Integer, MenuButton> entry) -> entry.getValue() == button)
        .map(Map.Entry::getKey).findFirst().orElseThrow();
    assertThat(button.clickable()).isTrue();
    button.action().click(new MenuClick(player, menus.session, slot, ClickKind.LEFT));
    platform.scheduler().advance(40);
  }

  private void settle() {
    platform.scheduler().advance(1);
  }

  private Skill<?> skill() {
    return registry.getSkill("golemancy");
  }

  private Adaptation<?> adaptation(Id id) {
    for (Adaptation<?> adaptation : skill().getAdaptations()) {
      if (adaptation.getId().equals(id)) {
        return adaptation;
      }
    }
    throw new AssertionError("No adaptation " + id);
  }

  private static final class Menus implements HostMenus {
    private volatile ChestMenu menu;
    private volatile Session session;

    @Override
    public MenuSession open(PlayerRef viewer, ChestMenu opened) {
      menu = opened;
      session = new Session(viewer, opened);
      return session;
    }

    @Override
    public MenuSession current(PlayerRef viewer) {
      return session;
    }

    @Override
    public void closeAll() {
      session = null;
    }

    @Override
    public StorageView openStorage(PlayerRef viewer, String title, int size, Consumer<StorageView> onClose) {
      return null;
    }

    @Override
    public StorageView currentStorage(PlayerRef viewer) {
      return null;
    }

    private final class Session implements MenuSession {
      private final PlayerRef viewer;
      private ChestMenu shown;
      private boolean open = true;

      private Session(PlayerRef viewer, ChestMenu shown) {
        this.viewer = viewer;
        this.shown = shown;
      }

      @Override
      public PlayerRef viewer() {
        return viewer;
      }

      @Override
      public ChestMenu menu() {
        return shown;
      }

      @Override
      public boolean isOpen() {
        return open && session == this;
      }

      @Override
      public void update(ChestMenu updated) {
        shown = updated;
        menu = updated;
      }

      @Override
      public void close() {
        open = false;
      }
    }
  }
}
