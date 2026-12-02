package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FirstVisitsTest {
  private static final Id JIGSAW = Id.minecraft("jigsaw");
  private static final Box AROUND = new Box(-64D, -64D, -64D, 64D, 320D, 64D);

  @TempDir
  Path data;

  @Test
  void anotherStructureOfTheSameTypeIsANewVisit() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakeWorld world = platform.world();
    FakePlayer player = platform.player("Wanderer", 0.5D, 61D, 0.5D);
    PlayerProfile profile = profile();
    FirstVisits.record(profile, player);

    world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(Id.minecraft("village_plains"), JIGSAW, AROUND)));
    assertThat(FirstVisits.record(profile, player)).isEqualTo(FirstVisits.Visit.STRUCTURE);

    world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(Id.minecraft("bastion_remnant"), JIGSAW, AROUND)));
    assertThat(FirstVisits.record(profile, player)).isEqualTo(FirstVisits.Visit.STRUCTURE);
    assertThat(FirstVisits.record(profile, player)).isEqualTo(FirstVisits.Visit.NONE);
  }

  private static PlayerProfile profile() {
    Map<String, Double> stats = new HashMap<>();
    PlayerProfile profile = mock(PlayerProfile.class);
    when(profile.stat(anyString())).thenAnswer(call -> stats.getOrDefault(call.<String>getArgument(0), 0D));
    doAnswer(call -> stats.merge(call.getArgument(0), call.<Double>getArgument(1), Double::sum))
        .when(profile).addStat(anyString(), anyDouble());
    return profile;
  }
}
