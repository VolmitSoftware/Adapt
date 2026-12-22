package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.TestStubs;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.viewer.ViewerHost;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ConcealmentTest {
  private static final UUID WATCHER = new UUID(0L, 1L);
  private static final UUID SOURCE = new UUID(0L, 2L);

  @Test
  void aVisibleSourceIsShownToItsWatchers() {
    assertThat(Concealment.hiddenFrom(player(WATCHER, false, Set.of(), GameMode.SURVIVAL), mob(false, Set.of()),
        host(true))).isFalse();
  }

  @Test
  void anInvisibleSourceIsHiddenFromOthers() {
    assertThat(Concealment.hiddenFrom(player(WATCHER, false, Set.of(), GameMode.SURVIVAL), mob(true, Set.of()),
        host(true))).isTrue();
  }

  @Test
  void aVeiledOrInvisibilityEffectedSourceIsHiddenFromOthers() {
    PlayerRef watcher = player(WATCHER, false, Set.of(), GameMode.SURVIVAL);

    assertThat(Concealment.hiddenFrom(watcher, player(SOURCE, false, Set.of(Concealment.VEIL), GameMode.SURVIVAL),
        host(true))).isTrue();
    assertThat(Concealment.hiddenFrom(watcher,
        player(SOURCE, false, Set.of(Id.minecraft("invisibility")), GameMode.SURVIVAL), host(true))).isTrue();
  }

  @Test
  void aSpectatorIsHiddenFromOthers() {
    assertThat(Concealment.hiddenFrom(player(WATCHER, false, Set.of(), GameMode.SURVIVAL),
        player(SOURCE, false, Set.of(), GameMode.SPECTATOR), host(true))).isTrue();
  }

  @Test
  void aSourceVanishedFromTheWatcherIsHidden() {
    assertThat(Concealment.hiddenFrom(player(WATCHER, false, Set.of(), GameMode.SURVIVAL), mob(false, Set.of()),
        host(false))).isTrue();
  }

  @Test
  void aHiddenPlayerStillSeesTheirOwnEffects() {
    PlayerRef self = player(SOURCE, true, Set.of(Concealment.VEIL), GameMode.SURVIVAL);

    assertThat(Concealment.hiddenFrom(self, self, host(false))).isFalse();
  }

  @Test
  void noSourceHidesNothing() {
    assertThat(Concealment.hiddenFrom(player(WATCHER, false, Set.of(), GameMode.SURVIVAL), null, host(false)))
        .isFalse();
  }

  private static ViewerHost host(boolean canSee) {
    return TestStubs.stub(ViewerHost.class, Map.of("canSee", (Object[] args) -> canSee));
  }

  private static MobRef mob(boolean invisible, Set<Id> effects) {
    return TestStubs.stub(MobRef.class, Map.of("uuid", (Object[] args) -> SOURCE,
        "isInvisible", (Object[] args) -> invisible, "hasEffect", (Object[] args) -> effects.contains((Id) args[0])));
  }

  private static PlayerRef player(UUID id, boolean invisible, Set<Id> effects, GameMode mode) {
    return TestStubs.stub(PlayerRef.class, Map.of("uuid", (Object[] args) -> id,
        "isInvisible", (Object[] args) -> invisible, "hasEffect", (Object[] args) -> effects.contains((Id) args[0]),
        "gameMode", (Object[] args) -> mode));
  }
}
