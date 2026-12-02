package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.BindingPort;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.TestContent;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ArchitectBindingRouteTest extends AdaptTestBase {
  private final Set<Id> held = new HashSet<>();
  private final BindingPort keys = new BindingPort() {
    @Override
    public boolean available() {
      return true;
    }

    @Override
    public boolean following(PlayerRef player, Binding binding) {
      return false;
    }

    @Override
    public boolean down(PlayerRef player, Binding binding) {
      return held.contains(binding.id());
    }
  };

  @BeforeEach
  void installPlatform() {
    TestCores.use(TestCores.install(TestPlatform.builder(dataFolder.toPath()).build().platform()));
  }

  @AfterEach
  void removeKeys() {
    AdaptPorts.uninstall(BindingPort.class);
    AdaptPorts.uninstall(ClientFeatures.class);
  }

  @Test
  void holdFollowsSneakingWithoutReportedKeys() {
    PlayerRef player = mock(PlayerRef.class);
    when(player.isSneaking()).thenReturn(true);

    assertThat(ArchitectFoundation.holding(player)).isTrue();
    assertThat(ArchitectPlacement.holding(player)).isTrue();
  }

  @Test
  void holdFollowsTheBindingOnItsOwnKey() {
    keyed();
    PlayerRef player = mock(PlayerRef.class);
    when(player.isSneaking()).thenReturn(true);

    assertThat(ArchitectFoundation.holding(player)).isFalse();
    held.add(ArchitectDeclarations.BIND_FOUNDATION.id());
    assertThat(ArchitectFoundation.holding(player)).isTrue();
    assertThat(ArchitectPlacement.holding(player)).isFalse();
  }

  @Test
  void placementLeavesSneakToItsBindingOnItsOwnKey() {
    keyed();
    ArchitectPlacement placement = TestContent.adaptation(Id.adapt("architect"), ArchitectPlacement::new);
    PlayerRef player = mock(PlayerRef.class);

    placement.on(new PlayerToggleSneakEvent(player, true));

    verify(player, never()).inventory();
  }

  @Test
  void holdFollowsSneakingWhileTheBindingSharesTheSneakKey() {
    AdaptPorts.install(BindingPort.class, new BindingPort() {
      @Override
      public boolean available() {
        return true;
      }
    });
    AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
        @Override
        public boolean renders(PlayerRef viewer, ClientFeature feature) {
          return feature == ClientFeature.BINDINGS;
        }
      });
    PlayerRef player = mock(PlayerRef.class);
    when(player.isSneaking()).thenReturn(true);

    assertThat(ArchitectFoundation.holding(player)).isTrue();
  }

  private void keyed() {
    AdaptPorts.install(BindingPort.class, keys);
    AdaptPorts.install(ClientFeatures.class, new ClientFeatures() {
      @Override
      public boolean renders(PlayerRef viewer, ClientFeature feature) {
        return feature == ClientFeature.BINDINGS;
      }
    });
  }

  @Test
  void bindingsAreDistinctAndListedUnderArchitect() {
    Set<Id> ids = new HashSet<>();
    for (Binding binding : ArchitectDeclarations.BINDINGS) {
      assertThat(ids.add(binding.id())).isTrue();
      assertThat(binding.category()).isEqualTo(ArchitectDeclarations.SKILL);
    }
  }
}
