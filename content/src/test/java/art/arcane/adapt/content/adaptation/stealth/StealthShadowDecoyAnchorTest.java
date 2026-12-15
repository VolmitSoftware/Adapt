package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.TestContent;
import art.arcane.adapt.EngineTestBase;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.entity.ArmorStandStyle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.platform.viewer.VirtualPlayer;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StealthShadowDecoyAnchorTest extends EngineTestBase {
  @Test
  void onlyTheOwnerStopsSeeingAnOverlappingDecoyAndCanStepBackOut() {
    PlayerRef owner = mock(PlayerRef.class);
    PlayerRef witness = mock(PlayerRef.class);
    Loc feet = new Loc(mock(WorldRef.class), 2, 64, 5);
    List<PlayerRef> viewers = List.of(owner, witness);
    for (PlayerRef viewer : viewers) {
      when(viewer.uuid()).thenReturn(UUID.randomUUID());
      when(viewer.isOnline()).thenReturn(true);
      when(viewer.eyeLocation()).thenReturn(feet.add(0, 1.62D, 0));
    }
    VirtualPlayer body = mock(VirtualPlayer.class);
    PacketPlayerDecoy decoy = new PacketPlayerDecoy(body, owner.uuid(), -1);
    decoy.refresh(feet, owner.eyeLocation(), true, viewers, 2, 2, 2);
    verify(body, never()).spawn(owner);
    verify(body).spawn(witness);

    Loc clear = owner.eyeLocation().add(0.6D, 0, 0);
    decoy.refresh(feet, clear, true, viewers, 2, 2, 2);
    verify(body).spawn(owner);
    decoy.refresh(feet, feet.add(0.1D, 1.27D, 0), true, viewers, 2, 2, 2);
    verify(body).destroy(owner);
    decoy.refresh(feet, feet.add(0, 2.4D, 0), true, viewers, 2, 2, 2);
    verify(body, times(2)).spawn(owner);
    verify(body, never()).destroy(witness);
    verify(body).spawn(witness);
  }

  @Test
  void fallbackShowsTheArmorStandWhenNoPacketPlayerIsAvailable() {
    StealthShadowDecoy adaptation = TestContent.adaptation(Id.adapt("stealth"), StealthShadowDecoy::new);
    LivingRef anchor = mock(LivingRef.class);
    PlayerRef owner = mock(PlayerRef.class);
    when(owner.name()).thenReturn("Owner");
    when(owner.inventory()).thenReturn(mock(PlayerInventoryRef.class));
    when(AdaptCore.platform().host().items()).thenReturn(mock(ItemOps.class));
    ViewerHost viewers = AdaptCore.platform().viewers();

    adaptation.configureLegacyVisual(anchor, owner);

    verify(viewers).setVisibleByDefault(anchor, true);
    verify(anchor).setInvisible(false);
  }

  @Test
  void anchorRemainsAttackableToMobsWithoutSpawningOnClients() {
    StealthShadowDecoy adaptation = TestContent.adaptation(Id.adapt("stealth"), StealthShadowDecoy::new);
    WorldRef world = mock(WorldRef.class);
    PlayerRef owner = mock(PlayerRef.class);
    LivingRef anchor = mock(LivingRef.class);
    Loc location = new Loc(world, 0, 64, 0);
    when(owner.uuid()).thenReturn(UUID.randomUUID());
    when(anchor.data()).thenReturn(mock(DataHolder.class));
    ArgumentCaptor<ArmorStandStyle> style = ArgumentCaptor.forClass(ArmorStandStyle.class);
    when(world.spawnArmorStand(eq(location), any(ArmorStandStyle.class), ArgumentMatchers.<Consumer<EntityRef>>any())).thenAnswer(invocation -> {
      Consumer<EntityRef> initializer = invocation.getArgument(2);
      initializer.accept(anchor);
      return anchor;
    });
    ViewerHost viewers = AdaptCore.platform().viewers();

    assertThat(adaptation.spawnAnchor(owner, location, false)).isSameAs(anchor);

    verify(world).spawnArmorStand(eq(location), style.capture(), ArgumentMatchers.<Consumer<EntityRef>>any());
    verify(anchor).setInvisible(false);
    verify(viewers).setVisibleByDefault(anchor, false);
    verify(anchor, never()).setInvisible(true);
    assertThat(style.getValue().marker()).isFalse();
    verify(anchor).setInvulnerable(false);
  }

  @Test
  void theDressedFallbackStandLocksItsCopiedGear() {
    StealthShadowDecoy adaptation = TestContent.adaptation(Id.adapt("stealth"), StealthShadowDecoy::new);
    WorldRef world = mock(WorldRef.class);
    PlayerRef owner = mock(PlayerRef.class);
    LivingRef anchor = mock(LivingRef.class);
    Loc location = new Loc(world, 0, 64, 0);
    when(owner.uuid()).thenReturn(UUID.randomUUID());
    when(anchor.data()).thenReturn(mock(DataHolder.class));
    ArgumentCaptor<ArmorStandStyle> style = ArgumentCaptor.forClass(ArmorStandStyle.class);
    when(world.spawnArmorStand(eq(location), any(ArmorStandStyle.class), ArgumentMatchers.<Consumer<EntityRef>>any())).thenReturn(anchor);

    adaptation.spawnAnchor(owner, location, true);

    verify(world).spawnArmorStand(eq(location), style.capture(), ArgumentMatchers.<Consumer<EntityRef>>any());
    assertThat(style.getValue().locked()).isTrue();
  }

  @Test
  void aGuardTurnsTheShortWayAndOnlyCoversTheFront() {
    assertThat(DecoyActor.turn(175F, -169F, 10F)).isEqualTo(185F);
    assertThat(DecoyActor.turn(0F, -90F, 28F)).isEqualTo(-28F);
    assertThat(DecoyActor.faces(0F, new Vec3(0D, 0D, 2D))).isTrue();
    assertThat(DecoyActor.faces(0F, new Vec3(0D, 3D, -1D))).isFalse();
    assertThat(DecoyActor.faces(0F, Vec3.UP)).isFalse();
  }
}
