package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Hunter, second ability: Lure Cloud draws monsters into a lingering cloud you brewed. */
class LureCloudTest {
  private static final double CENTER_Z = 10.5D;
  private static final long CLOUD_TICKS = 600L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private LureCloud lure;
  private boolean mutated;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillHunter.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void lure(int level) {
    if (mutated) {
      bench.kit.learn("brewing", "hunter", AbilitySlot.SECOND, level);
    } else {
      bench.ability("brewing", "hunter", AbilitySlot.SECOND, level);
      mutated = true;
    }
    lure = bench.handler("brewing", "hunter", AbilitySlot.SECOND, LureCloud.class);
  }

  /** A monster that records every path it is sent along. */
  private static final class Walker extends FakeMob {
    final List<Loc> paths = new ArrayList<>();

    Walker(Id type, Loc at) {
      super(type, at);
      trait(EntityTrait.MONSTER);
      trait(EntityTrait.ENEMY);
    }

    @Override
    public boolean pathTo(Loc destination, double speed) {
      paths.add(destination);
      return true;
    }
  }

  private Walker walker(String type, double offset) {
    return bench.world.add(new Walker(Id.minecraft(type), new Loc(bench.world, 0.5D + offset, SignatureBench.Y, CENTER_Z)));
  }

  private void cloud(ItemRef lingering) {
    FakeProjectile thrown = new FakeProjectile(lingering.type(), new Loc(bench.world, 0.5D, SignatureBench.Y, CENTER_Z));
    thrown.setShooter(bench.player);
    thrown.setItem(lingering);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"),
        new Loc(bench.world, 0.5D, SignatureBench.Y, CENTER_Z)));
    bench.adapt.post(new LingeringPotionSplashEvent(thrown, lingering, cloud));
  }

  private void cloud() {
    cloud(BrewTestKit.brewed(bench.player, Potions.Type.LINGERING, "poison"));
  }

  private void pass() {
    lure.onTick();
    bench.advance(1);
  }

  @Test
  void monstersAroundABrewedCloudAreSentToItsMiddle() {
    lure(1);
    List<?> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.LURE_CLOUD);
    Walker near = walker("zombie", 8D);
    Walker behind = walker("skeleton", -6D);

    cloud();
    pass();

    assertThat(near.paths).hasSize(1);
    assertThat(near.paths.get(0).z()).isEqualTo(CENTER_Z);
    assertThat(behind.paths).hasSize(1);
    assertThat(cues).isNotEmpty();
  }

  @Test
  void aMonsterPushedOutIsSentBackInAndOneInsideIsLeftAlone() {
    lure(1);
    Walker inside = walker("zombie", 1D);
    Walker pushed = walker("spider", 7D);
    cloud();

    pass();
    assertThat(inside.paths).isEmpty();
    assertThat(pushed.paths).hasSize(1);

    pushed.moveTo(new Loc(bench.world, 0.5D + 9D, SignatureBench.Y, CENTER_Z));
    pass();
    assertThat(pushed.paths).hasSize(2);
  }

  @Test
  void reachGrowsWithLevel() {
    lure(1);
    Walker far = walker("zombie", 14D);
    cloud();

    pass();
    assertThat(far.paths).isEmpty();

    lure(2);
    cloud();
    pass();
    assertThat(far.paths).isNotEmpty();
  }

  @Test
  void capLimitsHowManyAreDrawnAndGrowsWithLevel() {
    lure(1);
    List<Walker> crowd = new ArrayList<>();
    for (int i = 0; i < 26; i++) {
      crowd.add(walker("zombie", 4D + i * 0.2D));
    }
    cloud();

    pass();
    assertThat(crowd.stream().filter((Walker w) -> !w.paths.isEmpty()).count()).isEqualTo(12L);
  }

  @Test
  void theTopLevelDrawsTwentyFour() {
    lure(3);
    List<Walker> crowd = new ArrayList<>();
    for (int i = 0; i < 26; i++) {
      crowd.add(walker("zombie", 4D + i * 0.2D));
    }
    cloud();

    pass();
    assertThat(crowd.stream().filter((Walker w) -> !w.paths.isEmpty()).count()).isEqualTo(24L);
  }

  @Test
  void bossesVillagersAndNamedMobsIgnoreTheLure() {
    lure(3);
    Walker boss = walker("warden", 6D);
    Walker villager = walker("villager", 6D);
    Walker named = walker("zombie", 6D);
    named.setCustomName("Bob", true);
    Walker plain = walker("zombie", 6D);
    cloud();

    pass();

    assertThat(boss.paths).isEmpty();
    assertThat(villager.paths).isEmpty();
    assertThat(named.paths).isEmpty();
    assertThat(plain.paths).hasSize(1);
  }

  @Test
  void aCloudSomeoneElseBrewedDoesNothing() {
    lure(3);
    Walker zombie = walker("zombie", 6D);
    ItemRef theirs = Potions.vanilla(Potions.Type.LINGERING, Id.minecraft("poison"));
    Brews.stamp(theirs, UUID.randomUUID());

    cloud(theirs);
    pass();

    assertThat(zombie.paths).isEmpty();
    assertThat(lure.hasTickDemand()).isFalse();
  }

  @Test
  void theLureEndsWithTheCloud() {
    lure(3);
    Walker zombie = walker("zombie", 6D);
    cloud();
    pass();
    assertThat(zombie.paths).hasSize(1);

    bench.advance((int) CLOUD_TICKS + 1);
    lure.onTick();
    bench.advance(1);
    zombie.moveTo(new Loc(bench.world, 12D, SignatureBench.Y, CENTER_Z));
    pass();

    assertThat(zombie.paths).hasSize(1);
    assertThat(lure.hasTickDemand()).isFalse();
  }
}
