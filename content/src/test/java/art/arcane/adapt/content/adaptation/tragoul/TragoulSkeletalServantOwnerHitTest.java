package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.engine.minion.MinionIdentity;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.MemoryData;
import art.arcane.adapt.testkit.MockedEngine;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

class TragoulSkeletalServantOwnerHitTest {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
  private static final UUID RIVAL = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
  private static final DataKey<String> SERVANT_KEY = DataKey.adapt("tragoul_servant_owner", DataCodecs.STRING);

  @BeforeAll
  static void registerServants() {
    MinionIdentity.registerKind(TragoulSkeletalServant.MINION_KIND);
  }

  private MockedEngine engine;

  @BeforeEach
  void start() {
    engine = new MockedEngine(TestCores.install());
  }

  @AfterEach
  void stop() {
    engine.close();
    TestCores.clear();
  }

  @Test
  void aServantNeverHitsItsOwnerInMeleeOrWithItsArrows() {
    PlayerRef owner = player(OWNER);
    MobRef servant = servant(OWNER);

    assertThat(TragoulSkeletalServant.hitsOwnOwner(servant, owner)).isTrue();
    assertThat(TragoulSkeletalServant.hitsOwnOwner(arrow(servant), owner)).isTrue();
  }

  @Test
  void otherHitsOnThePlayerStillLand() {
    PlayerRef owner = player(OWNER);

    assertThat(TragoulSkeletalServant.hitsOwnOwner(servant(RIVAL), owner)).isFalse();
    assertThat(TragoulSkeletalServant.hitsOwnOwner(mob(), owner)).isFalse();
    assertThat(TragoulSkeletalServant.hitsOwnOwner(arrow(owner), owner)).isFalse();
    assertThat(TragoulSkeletalServant.hitsOwnOwner(null, owner)).isFalse();
  }

  private static PlayerRef player(UUID id) {
    PlayerRef player = mock(PlayerRef.class);
    lenient().when(player.uuid()).thenReturn(id);
    lenient().when(player.data()).thenReturn(new MemoryData());
    lenient().when(player.type()).thenReturn(Id.minecraft("player"));
    return player;
  }

  private static MobRef servant(UUID owner) {
    MobRef servant = mob();
    servant.data().set(SERVANT_KEY, owner.toString());
    lenient().when(servant.type()).thenReturn(Id.minecraft("skeleton"));
    return servant;
  }

  private static MobRef mob() {
    MobRef mob = mock(MobRef.class);
    MemoryData data = new MemoryData();
    lenient().when(mob.data()).thenReturn(data);
    lenient().when(mob.type()).thenReturn(Id.minecraft("zombie"));
    lenient().when(mob.uuid()).thenReturn(UUID.randomUUID());
    return mob;
  }

  private static ProjectileRef arrow(EntityRef shooter) {
    ProjectileRef arrow = mock(ProjectileRef.class);
    lenient().when(arrow.shooter()).thenReturn(shooter);
    lenient().when(arrow.uuid()).thenReturn(UUID.randomUUID());
    lenient().when(arrow.data()).thenReturn(new MemoryData());
    lenient().when(arrow.type()).thenReturn(Id.minecraft("arrow"));
    return arrow;
  }
}
