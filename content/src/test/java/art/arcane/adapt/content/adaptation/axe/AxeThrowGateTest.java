package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The throw gate a catch or a kill shortens is the one the next throw checks, and its glyph is marked anew. */
class AxeThrowGateTest extends AdaptTestBase {
  private static final Id AXE = Id.minecraft("iron_axe");

  @Test
  void scalingTheCooldownShortensTheGateTheNextThrowChecks() {
    Clocked cooldowns = new Clocked();
    PlayerRef player = player();
    AxeThrow throwing = new AxeThrow(owner(), cooldowns, mock(AxeThrow.Rules.class));

    throwing.startGate(player, AXE, 4_000L);
    cooldowns.now = 1_000L;
    AxeThrow.scaleCooldown(player, AXE, 0.5D);

    assertThat(cooldowns.shown).isEqualTo(1_500L);
    assertThat(cooldowns.remaining(player.uuid(), 1_500L)).isEqualTo(1_500L);
    verify(player).setCooldown(AXE, 30);
  }

  @Test
  void scalingToNothingOpensTheGateAndClearsTheItemCooldown() {
    Clocked cooldowns = new Clocked();
    PlayerRef player = player();
    AxeThrow throwing = new AxeThrow(owner(), cooldowns, mock(AxeThrow.Rules.class));

    throwing.startGate(player, AXE, 4_000L);
    AxeThrow.scaleCooldown(player, AXE, 0D);

    assertThat(cooldowns.isReady(player.uuid(), 4_000L)).isTrue();
    assertThat(cooldowns.cleared).isTrue();
    verify(player).setCooldown(AXE, 0);
  }

  private static Adaptation<?> owner() {
    Adaptation<?> owner = mock(Adaptation.class);
    when(owner.getId()).thenReturn(AxeThrowingAxe.ID);
    return owner;
  }

  private static PlayerRef player() {
    PlayerRef player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    return player;
  }

  /** Cooldowns on a clock the test moves. */
  private static final class Clocked implements Cooldowns {
    private final Map<UUID, Long> marks = new HashMap<>();
    long now;
    long shown;
    boolean cleared;

    @Override
    public boolean isReady(UUID player, long cooldownMillis) {
      return remaining(player, cooldownMillis) == 0L;
    }

    @Override
    public void mark(UUID player) {
      marks.put(player, now);
    }

    @Override
    public void mark(UUID player, long cooldownMillis) {
      marks.put(player, now);
      shown = cooldownMillis;
    }

    @Override
    public long remaining(UUID player, long cooldownMillis) {
      Long at = marks.get(player);
      return at == null ? 0L : Math.max(0L, cooldownMillis - (now - at));
    }

    @Override
    public void clear(UUID player) {
      marks.remove(player);
      cleared = true;
    }

    @Override
    public void shorten(UUID player, long cooldownMillis, long millis) {
      marks.computeIfPresent(player, (UUID id, Long at) -> at - millis);
    }

    @Override
    public void clearExpired(long cooldownMillis) {
      marks.values().removeIf((Long at) -> now - at >= cooldownMillis);
    }
  }
}
