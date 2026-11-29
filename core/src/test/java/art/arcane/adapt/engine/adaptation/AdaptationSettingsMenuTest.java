package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.internal.HostMenus;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuButton;
import art.arcane.adapt.platform.menu.MenuLayout;
import art.arcane.adapt.platform.menu.MenuRole;
import art.arcane.adapt.platform.menu.MenuSession;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.invocation.InvocationOnMock;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdaptationSettingsMenuTest {
  @TempDir
  Path data;

  private final List<ChestMenu> opened = new ArrayList<>();
  private FakePlayer player;
  private TestAdapt adapt;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    HostMenus menus = mock(HostMenus.class);
    when(menus.open(any(), any())).thenAnswer((InvocationOnMock invocation) -> {
      opened.add(invocation.getArgument(1));
      return mock(MenuSession.class);
    });
    TestPlatform platform = TestPlatform.builder(data).menus(menus).build();
    player = platform.player("Setter", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void theAdaptationSettingsAreAFormDressedInItsSkillsTheme() {
    Skill<?> swords = registry.getSkill("swords");

    AdaptationGuiSupport.openSettings(swords.getAdaptations().getFirst(), player, 0);

    ChestMenu menu = opened.getLast();
    assertThat(menu.layout()).isEqualTo(MenuLayout.FORM);
    assertThat(menu.theme()).isEqualTo(swords.getId());
    assertThat(menu.button(4).meta().role()).isEqualTo(MenuRole.HEADER);
  }
}
