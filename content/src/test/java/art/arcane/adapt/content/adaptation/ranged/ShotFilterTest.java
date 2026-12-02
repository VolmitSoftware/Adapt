package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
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

class ShotFilterTest {
  private static final Id TRIDENT = Id.minecraft("trident");

  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakeWorld world;

  @BeforeEach
  void start() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of());
    world = adapt.platform().world();
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void aRiptideTridentIsNeverALauncherEvenWhenListed() {
    FakeItem riptide = new FakeItem(TRIDENT, 1);
    riptide.setEnchantment(Id.minecraft("riptide"), 3);

    assertThat(ShotFilter.launcher(ShotFilter.BOWS_AND_TRIDENTS, riptide)).isFalse();
    assertThat(ShotFilter.launcher(ShotFilter.ANY, riptide)).isFalse();
    assertThat(ShotFilter.launcher(ShotFilter.BOWS, (FakeItem) null)).isFalse();
    assertThat(ShotFilter.launcher(ShotFilter.BOWS_AND_TRIDENTS, new FakeItem(TRIDENT, 1))).isTrue();
  }

  @Test
  void aLoyaltyTridentStaysALauncher() {
    FakeItem loyal = new FakeItem(TRIDENT, 1);
    loyal.setEnchantment(Id.minecraft("loyalty"), 3);

    assertThat(ShotFilter.launcher(ShotFilter.BOWS_AND_TRIDENTS, loyal)).isTrue();
    assertThat(ShotFilter.launcher(ShotFilter.BOWS, loyal)).isFalse();
  }

  @Test
  void aProjectileOffTheListIsIgnored() {
    FakeProjectile snowball = projectile("snowball");
    FakeProjectile trident = projectile("trident");

    assertThat(ShotFilter.projectile(ShotFilter.ARROWS, snowball)).isFalse();
    assertThat(ShotFilter.projectile(ShotFilter.ARROWS, trident)).isFalse();
    assertThat(ShotFilter.projectile(ShotFilter.ARROWS_AND_TRIDENTS, trident)).isTrue();
    assertThat(ShotFilter.projectile(ShotFilter.ANY, snowball)).isTrue();
    assertThat(ShotFilter.projectile(List.of(), snowball)).isFalse();
  }

  @Test
  void aTippedArrowMatchesByItsItemAndKeepsItsPotion() {
    FakeProjectile tipped = projectile("arrow");
    tipped.setItem(new FakeItem(Id.minecraft("tipped_arrow"), 1));

    assertThat(ShotFilter.projectile(List.of("minecraft:tipped_arrow"), tipped)).isTrue();
    assertThat(ShotFilter.projectile(List.of("minecraft:spectral_arrow"), tipped)).isFalse();
  }

  @Test
  void moddedIdsAreListedLikeVanillaOnes() {
    FakeProjectile modded = projectile("arrow");
    modded.setItem(new FakeItem(Id.of("archery", "flint_arrow"), 1));

    assertThat(ShotFilter.projectile(List.of("archery:flint_arrow"), modded)).isTrue();
    assertThat(ShotFilter.launcher(List.of("archery:longbow"), new FakeItem(Id.of("archery", "longbow"), 1))).isTrue();
  }

  private FakeProjectile projectile(String type) {
    return world.add(new FakeProjectile(Id.minecraft(type), new Loc(world, 0D, 64D, 0D)));
  }
}
