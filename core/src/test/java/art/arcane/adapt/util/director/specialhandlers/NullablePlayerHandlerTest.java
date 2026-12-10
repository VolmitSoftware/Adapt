package art.arcane.adapt.util.director.specialhandlers;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.command.KnownPlayer;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A player literally named "null" is a target like any other; only the omitted-argument sentinel falls back. */
class NullablePlayerHandlerTest extends AdaptTestBase {
  private PlayerRef named;

  @BeforeEach
  void onlinePlayerNamedNull() {
    named = mock(PlayerRef.class);
    when(named.name()).thenReturn("Null");
    when(named.uuid()).thenReturn(UUID.randomUUID());
    doReturn(null).when(core).getAdaptServer();
    PlatformHost host = core.getPlatform().host();
    when(host.onlinePlayers()).thenReturn(List.of(named));
    when(host.player("null")).thenReturn(named);
  }

  @Test
  void anOnlinePlayerNamedNullIsTheTarget() throws Exception {
    assertThat(new NullablePlayerHandler().parse("null", false)).isSameAs(named);
  }

  @Test
  void anOfflineCapablePlayerNamedNullIsTheTarget() throws Exception {
    KnownPlayer parsed = new NullableOfflinePlayerHandler().parse("null", false);

    assertThat(parsed).isNotNull();
    assertThat(parsed.uuid()).isEqualTo(named.uuid());
  }

  @Test
  void theSentinelAndBlankStillFallBackToTheSender() throws Exception {
    assertThat(new NullablePlayerHandler().parse("---", false)).isNull();
    assertThat(new NullablePlayerHandler().parse(" ", false)).isNull();
    assertThat(new NullableOfflinePlayerHandler().parse("---", false)).isNull();
    assertThat(new NullableOfflinePlayerHandler().parse("", false)).isNull();
  }
}
