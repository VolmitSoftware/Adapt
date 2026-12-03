package art.arcane.adapt.engine.item;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.engine.notification.Notifier;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OrbPartialUseTest extends AdaptTestBase {
  private SkillRegistry registry;
  private PlayerRef player;
  private AdaptPlayer adaptPlayer;

  @BeforeEach
  void setUpRuntime() {
    AdaptServer server = mock(AdaptServer.class);
    registry = mock(SkillRegistry.class);
    player = mock(PlayerRef.class);
    adaptPlayer = mock(AdaptPlayer.class);
    UUID playerId = UUID.randomUUID();
    when(core.getAdaptServer()).thenReturn(server);
    when(server.getSkillRegistry()).thenReturn(registry);
    when(server.getOnlineAdaptPlayer(playerId)).thenReturn(adaptPlayer);
    when(player.uuid()).thenReturn(playerId);
    when(adaptPlayer.isRuntimeReady()).thenReturn(true);
    when(adaptPlayer.getPlayer()).thenReturn(player);
    when(adaptPlayer.getNot()).thenReturn(mock(Notifier.class));
    when(adaptPlayer.getData()).thenReturn(new PlayerData());
  }

  @Test
  void experienceLoreShowsTheKeyOfAnUnresolvableSkill() {
    skill("adapt:herbalism", "Herbalism");
    List<String> lore = new ArrayList<>();

    assertThatCode(() -> ExperienceOrb.io.applyLore(experience("adapt:herbalism", 5D, "adapt:gone", 7D), lore))
        .doesNotThrowAnyException();

    assertThat(lore.get(0)).contains("Herbalism").doesNotContain("adapt:herbalism");
    assertThat(lore.get(1)).contains("adapt:gone");
  }

  @Test
  void knowledgeLoreShowsTheKeyOfAnUnresolvableSkill() {
    skill("adapt:herbalism", "Herbalism");
    List<String> lore = new ArrayList<>();

    assertThatCode(() -> KnowledgeOrb.io.applyLore(knowledge("adapt:herbalism", 3, "adapt:gone", 4), lore))
        .doesNotThrowAnyException();

    assertThat(lore.get(0)).contains("Herbalism").doesNotContain("adapt:herbalism");
    assertThat(lore.get(1)).contains("adapt:gone");
  }

  @Test
  void skillNameFallsBackToTheKeyWithoutARunningServer() {
    when(core.getAdaptServer()).thenReturn(null);

    assertThat(OrbUse.skillName("adapt:gone")).isEqualTo("adapt:gone");
  }

  @Test
  void experienceOrbGrantsAvailableLinesAndReportsTheSkippedKey() {
    PlayerSkillLine herbalism = line("adapt:herbalism");

    OrbUse use = experience("adapt:gone", 7D, "adapt:herbalism", 5D).apply(player);

    assertThat(use.consumed()).isTrue();
    assertThat(use.granted()).containsExactly("adapt:herbalism");
    assertThat(use.skipped()).containsExactly("adapt:gone");
    verify(herbalism).award(any(), any(), anyDouble(), any());
  }

  @Test
  void knowledgeOrbGrantsAvailableLinesAndReportsTheSkippedKey() {
    PlayerSkillLine herbalism = line("adapt:herbalism");

    OrbUse use = knowledge("adapt:gone", 4, "adapt:herbalism", 3).apply(player);

    assertThat(use.consumed()).isTrue();
    assertThat(use.granted()).containsExactly("adapt:herbalism");
    assertThat(use.skipped()).containsExactly("adapt:gone");
    verify(herbalism).grantKnowledge(3);
  }

  @Test
  void experienceOrbWithNoGrantableEntryGrantsNothing() {
    PlayerSkillLine herbalism = line("adapt:herbalism");
    PlayerSkillLine taming = line("adapt:taming");
    Map<String, Double> contents = new LinkedHashMap<>();
    contents.put("adapt:gone", 5D);
    contents.put("adapt:herbalism", 0D);
    contents.put("adapt:taming", Double.NaN);

    OrbUse use = new ExperienceOrb.Data(contents).apply(player);

    assertThat(use.ready()).isTrue();
    assertThat(use.consumed()).isFalse();
    assertThat(use.granted()).isEmpty();
    assertThat(use.skipped()).containsExactly("adapt:gone", "adapt:herbalism", "adapt:taming");
    verify(herbalism, never()).award(any(), any(), anyDouble(), any());
    verify(taming, never()).award(any(), any(), anyDouble(), any());
  }

  @Test
  void knowledgeOrbWithNoAvailableLineGrantsNothing() {
    Map<String, Integer> contents = new LinkedHashMap<>();
    contents.put("adapt:gone", 4);
    contents.put("adapt:herbalism", null);
    line("adapt:herbalism");

    OrbUse use = new KnowledgeOrb.Data(contents).apply(player);

    assertThat(use.ready()).isTrue();
    assertThat(use.consumed()).isFalse();
    assertThat(use.skipped()).containsExactly("adapt:gone", "adapt:herbalism");
  }

  @Test
  void aFailingExperienceAwardDoesNotStopTheOtherLines() {
    PlayerSkillLine herbalism = line("adapt:herbalism");
    PlayerSkillLine taming = line("adapt:taming");
    doThrow(new IllegalStateException("award failed")).when(herbalism).award(any(), any(), anyDouble(), any());

    OrbUse use = experience("adapt:herbalism", 5D, "adapt:taming", 6D).apply(player);

    assertThat(use.granted()).containsExactly("adapt:taming");
    assertThat(use.skipped()).containsExactly("adapt:herbalism");
    verify(taming).award(any(), any(), anyDouble(), any());
  }

  @Test
  void aFailingKnowledgeGrantDoesNotStopTheOtherLines() {
    PlayerSkillLine herbalism = line("adapt:herbalism");
    PlayerSkillLine taming = line("adapt:taming");
    doThrow(new IllegalStateException("grant failed")).when(herbalism).grantKnowledge(anyLong());

    OrbUse use = knowledge("adapt:herbalism", 3, "adapt:taming", 2).apply(player);

    assertThat(use.granted()).containsExactly("adapt:taming");
    assertThat(use.skipped()).containsExactly("adapt:herbalism");
    verify(taming).grantKnowledge(2);
  }

  private void skill(String key, String displayName) {
    Skill<?> skill = mock(Skill.class);
    when(skill.getDisplayName()).thenReturn(displayName);
    doReturn(skill).when(registry).getSkill(key);
  }

  private PlayerSkillLine line(String key) {
    PlayerSkillLine line = mock(PlayerSkillLine.class);
    when(adaptPlayer.getSkillLine(key)).thenReturn(line);
    return line;
  }

  private static ExperienceOrb.Data experience(String first, double firstXp, String second, double secondXp) {
    Map<String, Double> contents = new LinkedHashMap<>();
    contents.put(first, firstXp);
    contents.put(second, secondXp);
    return new ExperienceOrb.Data(contents);
  }

  private static KnowledgeOrb.Data knowledge(String first, int firstKnowledge, String second, int secondKnowledge) {
    Map<String, Integer> contents = new LinkedHashMap<>();
    contents.put(first, firstKnowledge);
    contents.put(second, secondKnowledge);
    return new KnowledgeOrb.Data(contents);
  }
}
