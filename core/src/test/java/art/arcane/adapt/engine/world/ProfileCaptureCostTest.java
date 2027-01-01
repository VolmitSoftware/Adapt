package art.arcane.adapt.engine.world;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.xp.XpAward;
import art.arcane.adapt.engine.world.PlayerSkillLine.RewardStalenessState;
import art.arcane.adapt.engine.xp.XpReceipt;
import art.arcane.adapt.util.common.io.Json;
import com.google.gson.stream.JsonWriter;
import com.sun.management.ThreadMXBean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.StringWriter;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prints what a save of a long-played profile costs the player thread, against writing the JSON there. It only
 * reports; set {@code ADAPT_PROFILE_COST=true} to run it.
 */
@EnabledIfEnvironmentVariable(named = "ADAPT_PROFILE_COST", matches = "true")
class ProfileCaptureCostTest extends AdaptTestBase {
  private static final int WARMUP = 2_000;
  private static final int SAMPLES = 1_000;
  private static final int BACKLOG = 200;
  private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();

  @Test
  void reportsTheCostOfOneSave() {
    PlayerData data = longPlayedProfile();
    assertThat(data.capture(false).json()).isEqualTo(written(data));

    ProfileSnapshot[] captures = new ProfileSnapshot[SAMPLES];
    Cost direct = measure(() -> written(data), null);
    Cost capture = measure(() -> data.capture(false), captures);
    Cost text = measureText(captures);
    System.out.printf("profile text                 : %,d characters%n", written(data).length());
    System.out.printf("player thread, JSON text     : %s%n", direct);
    System.out.printf("player thread, capture       : %s%n", capture);
    System.out.printf("persistence thread, JSON text: %s%n", text);
    System.out.printf("held by one waiting text     : %,d bytes%n", heldBy(() -> written(data)));
    System.out.printf("held by one waiting capture  : %,d bytes%n", heldBy(() -> data.capture(false)));
  }

  private static Cost measure(Supplier<?> save, Object[] results) {
    for (int index = 0; index < WARMUP; index++) {
      save.get();
    }
    long cpu = THREADS.getCurrentThreadCpuTime();
    long allocated = THREADS.getCurrentThreadAllocatedBytes();
    for (int index = 0; index < SAMPLES; index++) {
      Object result = save.get();
      if (results != null) {
        results[index] = result;
      }
    }
    return Cost.since(cpu, allocated);
  }

  private static Cost measureText(ProfileSnapshot[] captures) {
    long cpu = THREADS.getCurrentThreadCpuTime();
    long allocated = THREADS.getCurrentThreadAllocatedBytes();
    for (int index = 0; index < captures.length; index++) {
      captures[index].json();
      captures[index] = null;
    }
    return Cost.since(cpu, allocated);
  }

  /** Strings the live profile shares with a capture are already in use before the backlog, so they are not counted. */
  private static long heldBy(Supplier<?> save) {
    long before = usedHeap();
    List<Object> backlog = new ArrayList<>(BACKLOG);
    for (int index = 0; index < BACKLOG; index++) {
      backlog.add(save.get());
    }
    long held = usedHeap() - before;
    assertThat(backlog).hasSize(BACKLOG);
    return held / BACKLOG;
  }

  private static long usedHeap() {
    for (int index = 0; index < 3; index++) {
      System.gc();
    }
    Runtime runtime = Runtime.getRuntime();
    return runtime.totalMemory() - runtime.freeMemory();
  }

  private static String written(PlayerData data) {
    StringWriter output = new StringWriter();
    JsonWriter writer = new JsonWriter(output);
    writer.setIndent("  ");
    Json.NORMAL.toJson(data, PlayerData.class, writer);
    return output.toString();
  }

  private static PlayerData longPlayedProfile() {
    PlayerData data = new PlayerData();
    for (int skill = 0; skill < 30; skill++) {
      PlayerSkillLine line = new PlayerSkillLine();
      line.setLine("test:skill-" + skill);
      line.setXp(1234.567D * (skill + 1));
      for (int index = 0; index < 12; index++) {
        PlayerAdaptation adaptation = new PlayerAdaptation();
        adaptation.setId("test:adaptation-" + skill + "-" + index);
        adaptation.setLevel(1 + index % 5);
        line.getAdaptations().put(adaptation.getId(), adaptation);
      }
      for (int index = 0; index < 40; index++) {
        RewardStalenessState activity = new RewardStalenessState();
        activity.setPressure(index / 7D);
        activity.setLastAwardAt(1_790_000_000_000L + index);
        activity.setLastDecayAt(1_790_000_000_500L);
        line.getActivityStaleness().put("break:block-" + index, activity);
      }
      data.getSkillLines().put(line.getLine(), line);
    }
    for (int index = 0; index < 600; index++) {
      data.addStat("test.stat." + index, index * 1.37D);
      data.getSeenBlocks().isNewDiscovery("minecraft:block_" + index);
      data.getSeenItems().isNewDiscovery("minecraft:item_" + index);
    }
    for (int index = 0; index < 300; index++) {
      data.getSeenChunks().isNewDiscovery(new UUID(7L, 9L), index * 32, index);
      data.getXpEarnings().record(new XpReceipt("test:skill-" + index % 30, "source-" + index, XpAward.Kind.GAMEPLAY,
          index / 3D, index / 3D, index / 2D, index / 4D, index / 5D, 1_790_000_000_000L));
      data.getItemTransferXp().claim("minecraft:item_" + index, 3, 64, 5_000L, 1_790_000_000_000L);
    }
    return data;
  }

  private record Cost(double micros, long bytes) {
    private static Cost since(long cpu, long allocated) {
      long spent = THREADS.getCurrentThreadCpuTime() - cpu;
      long bytes = THREADS.getCurrentThreadAllocatedBytes() - allocated;
      return new Cost(spent / 1_000D / SAMPLES, bytes / SAMPLES);
    }

    @Override
    public String toString() {
      return "%,.1f us CPU, %,d bytes allocated".formatted(micros, bytes);
    }
  }
}
