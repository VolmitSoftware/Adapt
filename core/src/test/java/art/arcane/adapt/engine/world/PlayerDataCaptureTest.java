package art.arcane.adapt.engine.world;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.engine.addon.GolemData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.AbstractList;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class PlayerDataCaptureTest extends AdaptTestBase {
  private static final String MINING = "adapt:mining";

  @BeforeEach
  void declareSections() {
    GolemData.declare();
  }

  @Test
  void aCaptureKeepsTheProfileAsItStoodWhileThePlayerGoesOn() throws Exception {
    PlayerData data = new PlayerData();
    PlayerSkillLine mining = new PlayerSkillLine();
    mining.setLine(MINING);
    mining.setXp(40D);
    mining.setPooledXp(2.5D);
    PlayerAdaptation learned = new PlayerAdaptation();
    learned.setId("adapt:vein");
    learned.setLevel(2);
    mining.getAdaptations().put("adapt:vein", learned);
    data.getSkillLines().put(MINING, mining);
    data.addStat("blocks", 12D);
    data.getSeenBlocks().isNewDiscovery("minecraft:stone");
    data.getSeenChunks().isNewDiscovery(new UUID(1L, 2L), 3, 4);
    data.getItemTransferXp().claim("stone", 12, 64, 5000L, 1000L);
    data.section(GolemRoster.section()).setServantChannel("RED");

    String expected = data.toJson(true);
    ProfileSnapshot captured = data.capture(true);

    mining.setXp(900D);
    mining.setPooledXp(50D);
    learned.setLevel(5);
    mining.getAdaptations().clear();
    data.addStat("blocks", 1D);
    data.addStat("crafted", 1D);
    data.getSeenBlocks().isNewDiscovery("minecraft:dirt");
    data.getSeenChunks().isNewDiscovery(new UUID(1L, 2L), 4, 4);
    data.getItemTransferXp().claim("stone", 12, 64, 5000L, 1000L);
    data.section(GolemRoster.section()).setServantChannel("LIME");

    assertThat(onAnotherThread(captured)).isEqualTo(expected);
    assertThat(data.toJson(true)).isNotEqualTo(expected);
    PlayerData restored = PlayerData.fromJson(captured.json());
    assertThat(restored.getSkillLines().get(MINING).getXp()).isEqualTo(42.5D);
    assertThat(restored.section(GolemRoster.section()).servantChannel()).contains("RED");
  }

  @Test
  void writingTheTextReadsNothingFromTheLiveProfile() throws Exception {
    PlayerData data = new PlayerData();
    PlayerSkillLine mining = new PlayerSkillLine();
    CountedReads storage = new CountedReads();
    mining.getStorage().put("probe", storage);
    data.getSkillLines().put(MINING, mining);

    ProfileSnapshot captured = data.capture(false);
    int readsByTheOwner = storage.reads;
    assertThat(readsByTheOwner).isPositive();

    assertThat(onAnotherThread(captured)).contains("stored");
    assertThat(storage.reads).isEqualTo(readsByTheOwner);
  }

  private static String onAnotherThread(ProfileSnapshot captured) throws Exception {
    return CompletableFuture.supplyAsync(captured::json).get(10L, TimeUnit.SECONDS);
  }

  private static final class CountedReads extends AbstractList<String> {
    private int reads;

    @Override
    public String get(int index) {
      reads++;
      return "stored";
    }

    @Override
    public int size() {
      return 1;
    }
  }
}
