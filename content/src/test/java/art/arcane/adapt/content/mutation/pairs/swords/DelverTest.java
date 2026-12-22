package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Discovery, second ability: Delver hits harder and takes less damage inside generated structures. */
class DelverTest {
  private static final double HIT = 4D;

  @TempDir
  Path data;

  private LungeBench swords;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillDiscovery.class));
    bench = swords.bench;
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void swordHitsInsideAStructureDealTwentyPercentMoreAtLevelOne() {
    learn(1);
    structure();

    assertThat(strike().damage()).isCloseTo(HIT * 1.2D, within(1.0E-9D));
  }

  @Test
  void theBonusGrowsWithTheLevel() {
    learn(3);
    structure();

    assertThat(strike().damage()).isCloseTo(HIT * 1.4D, within(1.0E-9D));
  }

  @Test
  void outsideTheStructureBoundsNothingChanges() {
    learn(3);
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(Id.minecraft("fortress"), Id.minecraft("fortress"),
        Box.around(new Vec3(100D, 61D, 100D), 8D, 8D, 8D))));

    assertThat(strike().damage()).isEqualTo(HIT);
  }

  @Test
  void aBuiltCopyOfAStructureGivesNothing() {
    learn(3);
    for (int x = -4; x <= 4; x++) {
      for (int z = -4; z <= 4; z++) {
        bench.world.set(x, 60, z, "stone_bricks");
        bench.world.set(x, 61, z, "mossy_stone_bricks");
      }
    }

    assertThat(strike().damage()).isEqualTo(HIT);
    assertThat(hurt(10D).damage()).isEqualTo(10D);
  }

  @Test
  void aHitWithoutASwordIsNotBoosted() {
    learn(3);
    structure();
    bench.player.holding(FakeItem.tool("iron_axe", 250));

    assertThat(strike().damage()).isEqualTo(HIT);
  }

  @Test
  void creaturesHurtYouLessInsideAStructure() {
    learn(1);
    structure();

    assertThat(hurt(10D).damage()).isCloseTo(10D * 0.88D, within(1.0E-9D));
  }

  @Test
  void theGuardGrowsWithTheLevel() {
    learn(3);
    structure();

    assertThat(hurt(10D).damage()).isCloseTo(10D * 0.75D, within(1.0E-9D));
  }

  @Test
  void theGuardNeedsASwordInHand() {
    learn(3);
    structure();
    bench.player.holding(FakeItem.empty());

    assertThat(hurt(10D).damage()).isEqualTo(10D);
  }

  @Test
  void anotherPlayersBlowsAreNotSoftened() {
    learn(3);
    structure();
    FakePlayer rival = bench.platform.player("Rival", 2.5D, SignatureBench.Y, 0.5D);

    EntityDamageByEntityEvent blow = bench.kit.hit(rival, bench.player, 10D, false);

    assertThat(blow.damage()).isEqualTo(10D);
  }

  @Test
  void leavingTheStructureEndsTheBonusOnceTheCheckRuns() {
    learn(1);
    structure();
    assertThat(strike().damage()).isGreaterThan(HIT);

    bench.world.structuresAt(new ChunkPos(0, 0), List.of());
    bench.advance(25);

    assertThat(strike().damage()).isEqualTo(HIT);
  }

  @Test
  void theFirstEntryPlaysTheCueOnceAndLightsThePip() {
    learn(1);
    structure();
    Delver delver = bench.handler("swords", "discovery", AbilitySlot.SECOND, Delver.class);
    try (SwordsCueSpy spy = new SwordsCueSpy()) {
      delver.onTick();
      bench.advance(1);
      delver.onTick();
      bench.advance(1);

      List<SwordsCueSpy.Sent> sent = spy.named("delver");
      assertThat(sent).hasSize(1);
      assertThat(sent.get(0).fallbackParticles()).contains(Id.minecraft("glow"));
    }
  }

  @Test
  void withoutTheMutationAStructureGivesNothing() {
    structure();

    assertThat(strike().damage()).isEqualTo(HIT);
    assertThat(hurt(10D).damage()).isEqualTo(10D);
  }

  private void learn(int level) {
    bench.ability("swords", "discovery", AbilitySlot.SECOND, level);
    assertThat(bench.handler("swords", "discovery", AbilitySlot.SECOND, Delver.class)).isNotNull();
  }

  private void structure() {
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(Id.minecraft("bastion_remnant"), Id.minecraft("jigsaw"),
        Box.around(new Vec3(0D, 61D, 0D), 16D, 16D, 16D))));
  }

  private EntityDamageByEntityEvent strike() {
    FakeLiving brute = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    brute.setAttributeBase(Attributes.MAX_HEALTH, 1000D);
    brute.setAttributeBase(Attributes.ARMOR, 0D);
    brute.setHealth(1000D);
    return bench.kit.hit(bench.player, brute, HIT, false);
  }

  private EntityDamageByEntityEvent hurt(double damage) {
    FakeLiving brute = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    return DuelBenches.struck(bench, brute, damage);
  }
}
