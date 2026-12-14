package art.arcane.adapt.content.golem;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Scale tweens on a fake golem: the curve keeps an ease's overshoot and ends exactly on the target, every tick steps
 * the transient modifier along it, landing moves the end scale into the persistent modifier, and a replaced or
 * cancelled tween never lands.
 */
class ScaleTweenTest {
  private final Map<Id, AttributeMod> persistent = new LinkedHashMap<>();
  private final Map<Id, AttributeMod> transients = new LinkedHashMap<>();
  private final List<Runnable> due = new ArrayList<>();
  private LivingRef golem;
  private boolean silent;

  @BeforeEach
  void install() {
    AdaptCore core = TestCores.install();
    when(core.getPlatform().scheduler().runEntity(any(EntityRef.class), any(Runnable.class), anyLong(), any(Runnable.class)))
        .thenAnswer(call -> due.add(call.getArgument(1)));
    WorldRef world = mock(WorldRef.class);
    PlayerRef vanilla = mock(PlayerRef.class);
    when(vanilla.uuid()).thenReturn(UUID.randomUUID());
    when(world.players()).thenReturn(List.of(vanilla));
    golem = mock(LivingRef.class);
    when(golem.uuid()).thenReturn(UUID.randomUUID());
    when(golem.world()).thenReturn(world);
    when(golem.isValid()).thenReturn(true);
    when(golem.hasAttribute(Attributes.SCALE)).thenReturn(true);
    when(golem.attributeValue(Attributes.SCALE)).thenAnswer(call -> scale());
    when(golem.modifiers(Attributes.SCALE)).thenAnswer(call -> {
      List<AttributeMod> all = new ArrayList<>(persistent.values());
      all.addAll(transients.values());
      return all;
    });
    when(golem.setModifier(eq(Attributes.SCALE), any(AttributeMod.class))).thenAnswer(call -> {
      AttributeMod mod = call.getArgument(1);
      persistent.put(mod.key(), mod);
      return true;
    });
    when(golem.setTransientModifier(eq(Attributes.SCALE), any(AttributeMod.class))).thenAnswer(call -> {
      AttributeMod mod = call.getArgument(1);
      transients.put(mod.key(), mod);
      return true;
    });
    doAnswer(call -> {
      Id key = call.getArgument(1);
      persistent.remove(key);
      transients.remove(key);
      return null;
    }).when(golem).removeModifier(eq(Attributes.SCALE), any(Id.class));
    when(golem.isSilent()).thenAnswer(call -> silent);
    doAnswer(call -> {
      silent = call.getArgument(0);
      return null;
    }).when(golem).setSilent(anyBoolean());
  }

  @AfterEach
  void clear() {
    TestCores.clear();
  }

  @Test
  void theCurveKeepsOvershootAndEndsOnTheTarget() {
    float[] curve = ScaleTween.curve(0.36D, 1.0D, 12, Ease.OUT_BACK);

    assertThat(curve).hasSize(13);
    assertThat(curve[0]).isCloseTo(0.36F, within(1.0E-6F));
    assertThat(curve[12]).isEqualTo(1.0F);
    float peak = 0F;
    for (float scale : curve) {
      peak = Math.max(peak, scale);
    }
    assertThat(peak).isGreaterThan(1.0F);
    assertThat(ScaleTween.curve(1D, 99D, 4, Ease.LINEAR)[4]).isEqualTo((float) GolemScale.MAX_SCALE);
    assertThat(ScaleTween.curve(1D, 0.5D, 0, Ease.LINEAR)).containsExactly(0.5F);
  }

  @Test
  void everyTickStepsAlongTheCurveAndLandingPersistsTheEnd() {
    persistent.put(GolemScale.MODIFIER_KEY, new AttributeMod(GolemScale.MODIFIER_KEY, -0.64D,
        AttributeOperation.ADD_VALUE));
    AtomicInteger finished = new AtomicInteger();
    ScaleTween tween = ScaleTween.start(golem, 0.36D, 1.0D, 10, Ease.IN_OUT_SINE).onFinish(finished::incrementAndGet);
    float[] curve = ScaleTween.curve(0.36D, 1.0D, 10, Ease.IN_OUT_SINE);
    List<Double> seen = new ArrayList<>();
    seen.add(scale());
    for (int tick = 1; tick <= 10; tick++) {
      runTick();
      seen.add(scale());
    }

    for (int tick = 0; tick < 10; tick++) {
      assertThat(seen.get(tick)).isCloseTo(curve[tick], within(1.0E-5D));
    }
    assertThat(scale()).isCloseTo(1.0D, within(1.0E-9D));
    assertThat(transients).isEmpty();
    assertThat(persistent).doesNotContainKey(GolemScale.MODIFIER_KEY);
    assertThat(finished).hasValue(1);
    assertThat(tween.active()).isFalse();
    assertThat(ScaleTween.running(golem)).isNull();
    assertThat(silent).isFalse();
    verify(golem, atLeast(20)).setSilent(anyBoolean());
  }

  @Test
  void aReplacedTweenNeverLandsAndTheNewOneStartsWhereItStood() {
    AtomicInteger first = new AtomicInteger();
    ScaleTween grow = ScaleTween.start(golem, 1.0D, 2.0D, 10, Ease.LINEAR).onFinish(first::incrementAndGet);
    runTick();
    runTick();
    runTick();
    double stood = grow.scale();
    ScaleTween back = ScaleTween.start(golem, stood, 1.0D, 4, Ease.IN_OUT_SINE);
    assertThat(scale()).isCloseTo(stood, within(1.0E-5D));
    for (int tick = 0; tick < 12; tick++) {
      runTick();
    }

    assertThat(first).hasValue(0);
    assertThat(back.active()).isFalse();
    assertThat(scale()).isCloseTo(1.0D, within(1.0E-9D));
  }

  @Test
  void cancellingHoldsTheScaleWhereItStood() {
    ScaleTween tween = ScaleTween.start(golem, 1.0D, 0.5D, 8, Ease.LINEAR);
    runTick();
    runTick();
    double held = tween.scale();
    tween.cancel();
    for (int tick = 0; tick < 10; tick++) {
      runTick();
    }

    assertThat(scale()).isCloseTo(held, within(1.0E-5D));
    assertThat(ScaleTween.running(golem)).isNull();
  }

  @Test
  void aZeroLengthTweenLandsAtOnceAndStillRunsItsFinish() {
    AtomicInteger finished = new AtomicInteger();
    ScaleTween.start(golem, 1.0D, 0.36D, 0, Ease.LINEAR).onFinish(finished::incrementAndGet);

    assertThat(scale()).isCloseTo(0.36D, within(1.0E-9D));
    assertThat(finished).hasValue(1);
  }

  private void runTick() {
    List<Runnable> now = new ArrayList<>(due);
    due.clear();
    now.forEach(Runnable::run);
  }

  private double scale() {
    double value = 1D;
    for (AttributeMod mod : persistent.values()) {
      value += mod.amount();
    }
    for (AttributeMod mod : transients.values()) {
      value += mod.amount();
    }
    return value;
  }
}
