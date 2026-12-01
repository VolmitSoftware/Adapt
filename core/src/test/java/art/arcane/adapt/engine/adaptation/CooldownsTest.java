package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.volmlib.util.math.M;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

class CooldownsTest {
  @Test
  void readyChecksEvictExpiredEntries() {
    Map<UUID, Long> uses = new ConcurrentHashMap<>();
    UUID id = UUID.randomUUID();
    uses.put(id, M.ms() - 2_000L);
    Cooldowns cooldowns = new PlayerCooldowns(uses, null);

    assertThat(cooldowns.isReady(id, 1_000L)).isTrue();
    assertThat(uses).doesNotContainKey(id);
  }

  @Test
  void sweepsExpiredEntriesWithoutRemovingActiveCooldowns() {
    Map<UUID, Long> uses = new ConcurrentHashMap<>();
    UUID expired = UUID.randomUUID();
    UUID active = UUID.randomUUID();
    long now = M.ms();
    uses.put(expired, now - 2_000L);
    uses.put(active, now);
    Cooldowns cooldowns = new PlayerCooldowns(uses, null);

    cooldowns.clearExpired(1_000L);

    assertThat(uses).doesNotContainKey(expired);
    assertThat(uses).containsKey(active);
  }

  @Test
  void shorteningBringsTheEndOfACooldownSooner() {
    Map<UUID, Long> uses = new ConcurrentHashMap<>();
    UUID id = UUID.randomUUID();
    Cooldowns cooldowns = new PlayerCooldowns(uses, null);
    cooldowns.mark(id);

    cooldowns.shorten(id, 2_000L, 1_500L);
    assertThat(cooldowns.remaining(id, 2_000L)).isBetween(0L, 500L);

    cooldowns.shorten(id, 2_000L, 500L);
    assertThat(cooldowns.isReady(id, 2_000L)).isTrue();
  }

  @Test
  void shorteningAPlayerWithoutAMarkLeavesThemUnmarked() {
    Map<UUID, Long> uses = new ConcurrentHashMap<>();
    UUID id = UUID.randomUUID();

    new PlayerCooldowns(uses, null).shorten(id, 2_000L, 500L);

    assertThat(uses).doesNotContainKey(id);
  }
}
