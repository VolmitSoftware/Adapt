package art.arcane.adapt.engine.mutation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.ProgressMagic;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MutationEffectsTest {
  private static final Rgb FIRST = Rgb.of(0x00AAFF);
  private static final Rgb SECOND = Rgb.of(0xAA00FF);

  private static final java.util.List<String> SKILLS = java.util.List.of("agility", "architect", "axes", "blocking", "brewing", "chronos", "crafting",
        "discovery", "enchanting", "excavation", "golemancy", "herbalism", "hunter", "kinetics", "nether",
        "pickaxe", "ranged", "rift", "seaborne", "stealth", "swords", "taming", "tragoul", "unarmed");

  @Test
  void threeBriefMarksPerSlotWithDistinctTimingOrMotionBeforeColour() {
    var paths = new java.util.HashSet<java.util.List<Vec3>>();
    for (String lead : SKILLS) {
      for (String partner : SKILLS) {
        if (lead.equals(partner)) {
          continue;
        }
        SkillPair pair = new SkillPair(Id.adapt(lead), Id.adapt(partner));
        for (AbilitySlot ability : AbilitySlot.values()) {
          MutationSlot slot = new MutationSlot(pair, ability);
          MutationGesture gesture = MutationGesture.of(slot);
          assertThat(gesture).as(slot.toString()).isNotNull();
          var path = java.util.stream.IntStream.rangeClosed(0, 6).mapToObj(gesture::mark).toList();
          assertThat(path.stream().filter(java.util.Objects::nonNull).toList())
              .hasSize(3).allMatch(v -> v.isFinite() && v.length() < 16);
          assertThat(paths.add(path)).as(slot.toString()).isTrue();
        }
      }
    }
    assertThat(paths).hasSize(1656);
  }

  @Test
  void eachTimedMarkIsPrivateEvenWhenTheActorTurns() {
    PlayerRef player = mock(PlayerRef.class);
    MutationAdaptation source = mock(MutationAdaptation.class);
    MutationSlot slot = new MutationSlot(new SkillPair(Id.adapt("agility"), Id.adapt("rift")), AbilitySlot.SECOND);
    when(source.getSlot()).thenReturn(slot);
    WorldRef world = mock(WorldRef.class);
    when(player.location()).thenReturn(new Loc(world, 4, 64, 3, 0F, 0F));
    FxTimeline timeline = mock(FxTimeline.class, RETURNS_SELF);
    try (var fx = mockStatic(FxTimeline.class)) {
      fx.when(() -> FxTimeline.follow(source, player, FxKind.AESTHETIC, player)).thenReturn(timeline);
      MutationEffects.activate(source, player, FIRST, SECOND, MutationCue.FIGHT);
    }
    var frame = ArgumentCaptor.forClass(FxTimeline.Frame.class);
    int ticks = MutationGesture.of(slot).endTick() + 1;
    verify(timeline).duration(ticks);
    verify(timeline).frame(frame.capture());
    verify(timeline).start();
    FxEmitter emitter = mock(FxEmitter.class);
    FxEmitter personal = mock(FxEmitter.class);
    when(emitter.only(player)).thenReturn(personal);
    for (int tick = 0; tick < ticks; tick++) {
      when(player.eyeLocation()).thenReturn(new Loc(world, 4, 65.27D, 3, 0F, tick == 0 ? 90F : -90F));
      frame.getValue().render(emitter, tick, tick / (ticks - 1D));
    }
    verify(emitter, times(3)).only(player);
    var y = ArgumentCaptor.forClass(Double.class);
    verify(personal, times(3)).particle(eq(Particles.dustTransition(FIRST, SECOND, 0.48F)), eq(1),
        anyDouble(), y.capture(), anyDouble(), eq(0D), eq(0D));
    assertThat(y.getAllValues().getFirst()).isCloseTo(0.47D, within(1E-6));
    assertThat(y.getAllValues().getLast()).isCloseTo(2.07D, within(1E-6));
  }

  @ParameterizedTest
  @ValueSource(ints = {-90, 0, 90})
  void activationStaysBesideTheActorsAimEvenAtVerticalPitch(int pitch) {
    PlayerRef player = mock(PlayerRef.class);
    Adaptation<?> source = mock(Adaptation.class);
    Loc eye = new Loc(mock(WorldRef.class), 4, 65.27D, 3, 0F, pitch);
    when(player.eyeLocation()).thenReturn(eye);
    FxEmitter ambient = mock(FxEmitter.class);
    FxEmitter personal = mock(FxEmitter.class, RETURNS_SELF);
    when(ambient.only(player)).thenReturn(personal);
    try (var fx = mockStatic(Fx.class)) {
      fx.when(() -> Fx.now(source, eye, FxPriority.AMBIENT, FxKind.AESTHETIC, player)).thenReturn(ambient);
      MutationEffects.activate(source, player, FIRST, SECOND, MutationCue.FIGHT);
      var x = ArgumentCaptor.forClass(Double.class);
      var y = ArgumentCaptor.forClass(Double.class);
      var z = ArgumentCaptor.forClass(Double.class);
      verify(personal, times(3)).particle(eq(Particles.dustTransition(FIRST, SECOND, 0.48F)), eq(1),
          x.capture(), y.capture(), z.capture(), eq(0D), eq(0D));
      for (int i = 0; i < 3; i++) {
        assertThat(x.getAllValues().get(i)).isCloseTo(-0.20D - i * 0.09D, within(1E-9D));
        assertThat(y.getAllValues().get(i) * eye.direction().y() + z.getAllValues().get(i) * eye.direction().z())
            .isCloseTo(0.8D, within(1E-9D));
      }
    }
  }

  @Test
  void orderedParentsEachBringTheirOwnGestureAndConvergeWithoutAColourCue() {
    var motions = new java.util.HashSet<java.util.List<Vec3>>();
    for (String skill : SKILLS) {
      var path = ProgressMagic.LEVEL_UP.flights(Id.adapt(skill), 1).getFirst();
      for (boolean lead : new boolean[]{true, false}) {
        var trail = java.util.stream.IntStream.range(0, 32)
            .mapToObj(t -> MutationEffects.mergePoint(path, t / 31D, lead)).toList();
        assertThat(trail).allMatch(Vec3::isFinite);
        assertThat(trail.getLast().distance(new Vec3(0, 2.3D, 0))).isLessThan(1E-8D);
        assertThat(motions.add(trail)).as(skill).isTrue();
      }
    }
    assertThat(motions).hasSize(48);
  }

  @Test
  void mergeFinishesOnceWhereTheTwoStrandsMeet() {
    PlayerRef player = mock(PlayerRef.class);
    Skill<?> lead = mock(Skill.class);
    Skill<?> partner = mock(Skill.class);
    when(lead.getColor()).thenReturn(FIRST);
    when(partner.getColor()).thenReturn(FIRST);
    FxTimeline timeline = mock(FxTimeline.class, RETURNS_SELF);
    try (var fx = mockStatic(FxTimeline.class)) {
      fx.when(() -> FxTimeline.follow(lead, player, FxKind.AESTHETIC, player)).thenReturn(timeline);
      MutationEffects.merge(lead, partner, player);
    }
    ArgumentCaptor<FxTimeline.Frame> frame = ArgumentCaptor.forClass(FxTimeline.Frame.class);
    verify(timeline).duration(32);
    verify(timeline).frame(frame.capture());
    verify(timeline).start();
    FxEmitter emitter = mock(FxEmitter.class, RETURNS_SELF);
    for (int tick = 0; tick < 32; tick++) {
      frame.getValue().render(emitter, tick, tick / 31D);
    }
    var strands = ArgumentCaptor.forClass(ParticleSpec.class);
    verify(emitter, times(64)).particle(strands.capture(), eq(1), anyDouble(), anyDouble(), anyDouble(), eq(0D), eq(0D));
    assertThat(strands.getAllValues()).containsOnly(Particles.dustTransition(FIRST, Rgb.of(0x00557F), 0.95F),
        Particles.dustTransition(Rgb.of(0x00557F), FIRST, 0.95F));
    verify(emitter).particle(Particles.END_ROD, 3, 0, 2.3D, 0, 0.045D, 0.02D);
  }
}
