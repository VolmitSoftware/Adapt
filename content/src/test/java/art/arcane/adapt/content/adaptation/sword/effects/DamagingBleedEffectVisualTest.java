package art.arcane.adapt.content.adaptation.sword.effects;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DamagingBleedEffectVisualTest {
  private static final Id CRIMSON_ROOTS = Id.minecraft("crimson_roots");
  private static final Id LARGE_FERN = Id.minecraft("large_fern");
  private static final int STAIN_PARTS = 5;

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakeWorld world;
  private ContentComponent owner;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of());
    world = platform.world();
    owner = mock(ContentComponent.class);
    when(owner.areParticlesEnabled()).thenReturn(true);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void damagingBleedLeavesABloodStainUnderTheTargetAndPulsesDamageEachRun() {
    world.set(2, 63, 0, "stone");
    FakePlayer caster = new FakePlayer("Caster", new Loc(world, 0, 64, 0));
    FakeLiving target = new FakeLiving(Id.minecraft("zombie"), new Loc(world, 2.5D, 64D, 0.5D));

    new DamagingBleedEffect(new DamagingBleedEffect.DamageContext(1.25D, target, caster)).start(owner, CRIMSON_ROOTS, 3, 5);

    assertThat(world.blockDisplays()).isEmpty();
    platform.scheduler().advance(1);
    assertThat(world.blockDisplays()).hasSize(STAIN_PARTS);
    assertThat(target.damageTaken()).isEqualTo(1.25D);
    platform.scheduler().advance(4);
    assertThat(world.blockDisplays()).hasSize(STAIN_PARTS);
    platform.scheduler().advance(1);
    assertThat(world.blockDisplays()).hasSize(STAIN_PARTS * 2);
    platform.scheduler().advance(40);

    assertThat(world.blockDisplays()).hasSize(STAIN_PARTS * 3).allSatisfy((FakeWorld.DisplayRequest stain) -> {
      assertThat(stain.block().type()).isEqualTo(Id.minecraft("red_concrete"));
      assertThat(stain.location().y()).isEqualTo(64D);
      assertThat(stain.location().x()).isBetween(2.1D, 2.9D);
    });
    assertThat(target.damageTaken()).isEqualTo(3.75D);
    assertThat(target.lastDamageType()).isEqualTo(Id.minecraft("magic"));
    assertThat(target.lastDamageSource()).isSameAs(caster);
    assertThat(platform.fx().blockBreaks()).isEmpty();
    assertThat(platform.fx().particles()).isEmpty();
  }

  @Test
  void visualBleedDealsNoDamageAndStainsGreenForPlantMatter() {
    world.set(0, 69, 0, "stone");
    FakeLiving target = new FakeLiving(Id.minecraft("pig"), new Loc(world, 0.5D, 70D, 0.5D));

    DamagingBleedEffect.startVisual(owner, null, target, LARGE_FERN, 4, 5);
    platform.scheduler().advance(60);

    assertThat(world.blockDisplays()).hasSize(STAIN_PARTS * 4)
        .allSatisfy((FakeWorld.DisplayRequest stain) -> assertThat(stain.block().type()).isEqualTo(Id.minecraft("slime_block")));
    assertThat(target.damageTaken()).isZero();
  }

  @Test
  void noStainWithoutGroundBelow() {
    FakeEntity target = new FakeEntity(Id.minecraft("armor_stand"), new Loc(world, 1.5D, 70.2D, 3.5D));

    DamagingBleedEffect.startVisual(owner, null, target, LARGE_FERN, 2, 5);
    platform.scheduler().advance(20);

    assertThat(world.blockDisplays()).isEmpty();
    assertThat(platform.fx().blockBreaks()).isEmpty();
  }

  @Test
  void bleedStopsOnceTheTargetDies() {
    world.set(0, 63, 0, "stone");
    FakeLiving target = new FakeLiving(Id.minecraft("zombie"), new Loc(world, 0.5D, 64D, 0.5D));

    DamagingBleedEffect.startVisual(owner, null, target, LARGE_FERN, 10, 5);
    platform.scheduler().advance(6);
    target.setDead(true);
    platform.scheduler().advance(60);

    assertThat(world.blockDisplays()).hasSize(STAIN_PARTS * 2);
  }
}
