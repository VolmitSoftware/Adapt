package art.arcane.adapt.content.fx.ceremony;

import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.engine.masterwork.MasteryMoment;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MasteryFlightsTest {
  @Test
  void everyRegisteredGroupLeavesMemberIconsInTheMenu(@TempDir Path data) {
    TestPlatform platform = TestPlatform.builder(data).build();
    try (TestAdapt adapt = TestAdapt.start(platform, new BuiltinAddon())) {
      WorldRef world = mock(WorldRef.class);
      when(world.uid()).thenReturn(UUID.randomUUID());
      when(world.isLoaded()).thenReturn(true);
      PlayerRef player = mock(PlayerRef.class);
      when(player.uuid()).thenReturn(UUID.randomUUID());
      when(player.isOnline()).thenReturn(true);
      when(player.world()).thenReturn(world);
      when(player.location()).thenReturn(new Loc(world, 0, 64, 0));
      when(world.players()).thenReturn(List.of(player));
      int groups = 0;
      for (Skill<?> skill : adapt.core().getAdaptServer().getSkillRegistry().getSkills()) {
        for (Mastery mastery : skill.getMasteries()) {
          MasteryMoment.bought(skill, mastery, player, false);
          assertThat(platform.log().errors()).isEmpty();
          verify(world, org.mockito.Mockito.never()).spawnItemDisplay(any(Loc.class), any(ItemRef.class), any());
          platform.scheduler().advance(64);
          assertThat(MasterworkCeremonies.INSTANCE.running()).isZero();
          groups++;
        }
      }
      assertThat(groups).isGreaterThanOrEqualTo(70);
    }
  }
}
