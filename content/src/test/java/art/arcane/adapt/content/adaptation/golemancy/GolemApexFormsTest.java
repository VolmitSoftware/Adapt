package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.component.ComponentHost;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.PlacedAdaptations;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GolemApexFormsTest extends AdaptTestBase {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  private final UUID owner = UUID.randomUUID();
  private final List<EntityRef> nearby = new ArrayList<>();
  private MockedStatic<GolemancyRuntime> runtime;
  private MockedStatic<AdaptApi> scheduling;
  private WorldRef world;
  private PlayerRef player;

  @BeforeEach
  void construct() {
    runtime = mockStatic(GolemancyRuntime.class);
    runtime.when(() -> GolemancyRuntime.handle(any())).thenReturn(Optional.empty());
    AdaptScheduler adaptScheduler = mock(AdaptScheduler.class);
    lenient().when(adaptScheduler.runEntity(any(), any(Runnable.class))).thenAnswer(invocation -> {
      invocation.<Runnable>getArgument(1).run();
      return true;
    });
    scheduling = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    scheduling.when(AdaptApi::scheduler).thenReturn(adaptScheduler);
    world = mock(WorldRef.class);
    lenient().when(world.uid()).thenReturn(UUID.randomUUID());
    lenient().when(world.nearbyEntities(any(Vec3.class), anyDouble(), anyDouble(), anyDouble())).thenAnswer(invocation -> List.copyOf(nearby));
    player = mock(PlayerRef.class);
    lenient().when(player.uuid()).thenReturn(owner);
  }

  @AfterEach
  void close() {
    scheduling.close();
    runtime.close();
  }

  @Test
  void aFrostGolemSlowsHostileMobsWithinFourBlocksOnly() {
    MobRef golem = golem(Id.minecraft("snow_golem"), new Loc(world, 0.5D, 64D, 0.5D));
    loaded(handle(golem, GolemBody.FROST));
    LivingRef close = living(new Loc(world, 3.5D, 64D, 0.5D), true);
    LivingRef passive = living(new Loc(world, 2.5D, 64D, 0.5D), false);
    LivingRef far = living(new Loc(world, 0.5D, 64D, 5.5D), true);
    GolemFrostFrame frost = frost(true);

    frost.apexAura(player);

    ArgumentCaptor<EffectInstance> effect = ArgumentCaptor.forClass(EffectInstance.class);
    verify(close).addEffect(effect.capture());
    assertThat(effect.getValue().type()).isEqualTo(SLOWNESS);
    verify(passive, never()).addEffect(any());
    verify(far, never()).addEffect(any());
  }

  @Test
  void theAuraNeedsTheGolemsGroupAnAwakeFrostGolemAndATargetTheOwnerMayHurt() {
    MobRef frostGolem = golem(Id.minecraft("snow_golem"), new Loc(world, 0.5D, 64D, 0.5D));
    GolemHandle frostHandle = handle(frostGolem, GolemBody.FROST);
    MobRef ironGolem = golem(Id.minecraft("iron_golem"), new Loc(world, 0.5D, 64D, 0.5D));
    loaded(frostHandle, handle(ironGolem, GolemBody.IRON));
    LivingRef hostile = living(new Loc(world, 2.5D, 64D, 0.5D), true);

    frost(false).apexAura(player);
    verify(hostile, never()).addEffect(any());

    GolemFrostFrame protectedArea = frost(true);
    doReturn(false).when(protectedArea).canChill(any(), any());
    protectedArea.apexAura(player);
    verify(hostile, never()).addEffect(any());

    when(frostHandle.isDormant()).thenReturn(true);
    frost(true).apexAura(player);
    verify(hostile, never()).addEffect(any());
  }

  @Test
  void theAuraRadiusComesFromConfig() {
    GolemFrostFrame frost = PlacedAdaptations.on(SkillGolemancy.ID, GolemFrostFrame::new);
    assertThat(new GolemFrostFrame.Config().masterworkApexSlowRadius).isEqualTo(4D);
    assertThat(ComponentHost.of(frost).reloadConfigSnapshot("masterworkApexSlowRadius = 99.0\nmasterworkApexPulseMillis = 10\n",
        dataFolder.toPath().resolve("apex.toml").toFile(), false)).isTrue();
    assertThat(frost.getConfig().masterworkApexSlowRadius).isEqualTo(16D);
    assertThat(frost.getConfig().masterworkApexPulseMillis).isEqualTo(250L);
    assertThat(frost.apexFormsValues()).containsEntry("frost_radius", "16");
  }

  @Test
  void aCopperGolemsOwnHitStartsStaticOverdriveOncePerCooldown() {
    MobRef golem = golem(Id.minecraft("copper_golem"), new Loc(world, 0.5D, 64D, 0.5D));
    GolemHandle handle = handle(golem, GolemBody.COPPER);
    runtime.when(() -> GolemancyRuntime.handle(golem)).thenReturn(Optional.of(handle));
    GolemCopperFrame copper = copper(true);

    copper.on(hit(golem));
    copper.on(hit(golem));

    verify(copper, times(1)).boost(golem, 1200);
    assertThat(copper.hasTickDemand()).isTrue();
    assertThat(new GolemCopperFrame.Config().masterworkApexHitCooldownSeconds).isEqualTo(20);
    assertThat(copper.apexFormsValues()).containsEntry("overdrive_cooldown", "20 seconds");
  }

  @Test
  void hitsStartNothingWithoutTheGroupOrWhileOverdriveIsSwitchedOff() {
    MobRef golem = golem(Id.minecraft("copper_golem"), new Loc(world, 0.5D, 64D, 0.5D));
    GolemHandle handle = handle(golem, GolemBody.COPPER);
    runtime.when(() -> GolemancyRuntime.handle(golem)).thenReturn(Optional.of(handle));

    GolemCopperFrame without = copper(false);
    without.on(hit(golem));
    verify(without, never()).boost(any(MobRef.class), anyInt());

    GolemCopperFrame switchedOff = copper(true);
    doReturn(false).when(switchedOff).allowsOverdrive(any());
    switchedOff.on(hit(golem));
    verify(switchedOff, never()).boost(any(MobRef.class), anyInt());
  }

  private GolemFrostFrame frost(boolean group) {
    GolemFrostFrame frost = spy(PlacedAdaptations.on(SkillGolemancy.ID, GolemFrostFrame::new));
    doReturn(group).when(frost).apexForms(owner);
    lenient().doReturn(true).when(frost).canChill(any(), any());
    return frost;
  }

  private GolemCopperFrame copper(boolean group) {
    GolemCopperFrame copper = spy(PlacedAdaptations.on(SkillGolemancy.ID, GolemCopperFrame::new));
    doReturn(group).when(copper).apexForms(owner);
    lenient().doReturn(true).when(copper).allowsOverdrive(any());
    lenient().doNothing().when(copper).boost(any(MobRef.class), anyInt());
    return copper;
  }

  private void loaded(GolemHandle... handles) {
    GolemRegistry registry = mock(GolemRegistry.class);
    when(registry.loadedOf(owner)).thenReturn(List.of(handles));
    runtime.when(GolemancyRuntime::registry).thenReturn(Optional.of(registry));
  }

  private GolemHandle handle(MobRef golem, GolemBody body) {
    GolemHandle handle = mock(GolemHandle.class);
    lenient().when(handle.id()).thenReturn(UUID.randomUUID());
    lenient().when(handle.owner()).thenReturn(owner);
    lenient().when(handle.body()).thenReturn(body);
    lenient().when(handle.entity()).thenReturn(golem);
    return handle;
  }

  private MobRef golem(Id type, Loc at) {
    MobRef golem = mock(MobRef.class);
    lenient().when(golem.uuid()).thenReturn(UUID.randomUUID());
    lenient().when(golem.type()).thenReturn(type);
    lenient().when(golem.location()).thenReturn(at);
    lenient().when(golem.world()).thenReturn(world);
    lenient().when(golem.isValid()).thenReturn(true);
    return golem;
  }

  private LivingRef living(Loc at, boolean hostile) {
    LivingRef living = mock(LivingRef.class);
    lenient().when(living.uuid()).thenReturn(UUID.randomUUID());
    lenient().when(living.location()).thenReturn(at);
    lenient().when(living.has(EntityTrait.ENEMY)).thenReturn(hostile);
    nearby.add(living);
    return living;
  }

  private static EntityDamageByEntityEvent hit(MobRef golem) {
    EntityDamageByEntityEvent event = mock(EntityDamageByEntityEvent.class);
    lenient().when(event.damager()).thenReturn(golem);
    return event;
  }
}
