package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Excavation, first ability: Quickmud turns a harmful splash on soft ground into a rooting patch. */
class QuickmudTest {
  private static final int GROUND = SignatureBench.Y - 1;
  private static final double JUMP = 0.42D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillExcavation.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void floor(String type, int half) {
    for (int dx = -half; dx <= half; dx++) {
      for (int dz = -half; dz <= half; dz++) {
        bench.world.set(4 + dx, GROUND, 4 + dz, type);
      }
    }
  }

  private void hit(ItemRef potion) {
    BlockRef block = bench.world.blockAt(4, GROUND, 4);
    FakeProjectile thrown = new FakeProjectile(potion.type(), block.center());
    thrown.setShooter(bench.player);
    thrown.setItem(potion);
    bench.adapt.post(new ProjectileHitEvent(thrown, null, block, BlockFace.UP));
  }

  private ItemRef poison() {
    return BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison");
  }

  @Test
  void aHarmfulSplashOnSandRootsAndDosesTheMobOnThePatchAtLevelOne() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 1);
    floor("sand", 3);
    FakeLiving husk = MutationKit.zombie(bench.world, 5.5D, SignatureBench.Y, 3.5D);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.QUICKMUD);

    hit(poison());
    bench.advance(2);

    assertThat(Roots.rooted(husk)).isTrue();
    assertThat(husk.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 60, 0));
    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().integer("size", 0)).isEqualTo(3);
    assertThat(cues.getFirst().args().integer("ticks", 0)).isEqualTo(120);
    assertThat(cues.getFirst().args().id("block", null)).isEqualTo(Id.minecraft("sand"));

    bench.advance(140);
    assertThat(Roots.rooted(husk)).isFalse();
  }

  @Test
  void theLevelWidensAndLengthensThePatch() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 3);
    floor("dirt", 3);
    FakeLiving far = MutationKit.zombie(bench.world, 7.5D, SignatureBench.Y, 4.5D);

    hit(poison());
    bench.advance(180);

    assertThat(Roots.rooted(far)).isTrue();
    assertThat(far.effect(BrewTestKit.POISON)).isNotNull();
    bench.advance(40);
    assertThat(Roots.rooted(far)).isFalse();
  }

  @Test
  void aLevelOnePatchMissesAMobTwoBlocksOut() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 1);
    floor("dirt", 3);
    FakeLiving far = MutationKit.zombie(bench.world, 6.5D, SignatureBench.Y, 4.5D);

    hit(poison());
    bench.advance(25);

    assertThat(Roots.rooted(far)).isFalse();
    assertThat(far.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void onlySoftGroundTriggers() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 3);
    floor("stone", 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 4.5D);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.QUICKMUD);

    hit(poison());
    bench.advance(25);

    assertThat(Roots.rooted(zombie)).isFalse();
    assertThat(cues).isEmpty();
  }

  @Test
  void aHelpfulSplashMakesNoQuickmud() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 3);
    floor("sand", 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 4.5D);

    hit(BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "swiftness"));
    bench.advance(10);

    assertThat(Roots.rooted(zombie)).isFalse();
  }

  @Test
  void noBlockChanges() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 3);
    floor("gravel", 3);

    hit(poison());
    bench.advance(220);

    for (int dx = -3; dx <= 3; dx++) {
      for (int dz = -3; dz <= 3; dz++) {
        assertThat(bench.world.blockAt(4 + dx, GROUND, 4 + dz).type()).isEqualTo(Id.minecraft("gravel"));
        assertThat(bench.world.blockAt(4 + dx, SignatureBench.Y, 4 + dz).isAir()).isTrue();
      }
    }
  }

  @Test
  void bossesAreNotRooted() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 3);
    floor("dirt", 1);
    FakeLiving boss = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 4.5D);
    boss.trait(EntityTrait.BOSS);

    hit(poison());
    bench.advance(5);

    assertThat(Roots.rooted(boss)).isFalse();
    assertThat(boss.effect(BrewTestKit.POISON)).isNotNull();
  }

  @Test
  void playersAreSlowedAndCanJumpOutOnTheGap() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 3);
    floor("mud", 1);
    FakePlayer rival = bench.platform.player("Rival", 4.5D, SignatureBench.Y, 4.5D);
    rival.setAttributeBase(Attributes.JUMP_STRENGTH, JUMP);

    hit(poison());
    bench.advance(2);
    assertThat(Roots.rooted(rival)).isFalse();
    assertThat(rival.effect(BrewTestKit.SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(rival.attributeValue(Attributes.JUMP_STRENGTH)).isCloseTo(0D, within(1.0E-9D));

    bench.advance(32);
    assertThat(rival.attributeValue(Attributes.JUMP_STRENGTH)).isCloseTo(JUMP, within(1.0E-9D));

    bench.advance(10);
    assertThat(rival.attributeValue(Attributes.JUMP_STRENGTH)).isCloseTo(0D, within(1.0E-9D));
  }

  @Test
  void theThrowerOnThePatchIsLeftAlone() {
    bench.ability("brewing", "excavation", AbilitySlot.FIRST, 1);
    floor("dirt", 1);
    bench.player.setAttributeBase(Attributes.JUMP_STRENGTH, JUMP);
    bench.player.moveTo(bench.world.blockAt(4, SignatureBench.Y, 4).center().add(0D, -0.5D, 0D));

    hit(poison());
    bench.advance(21);

    assertThat(bench.player.effect(BrewTestKit.POISON)).isNull();
    assertThat(bench.player.effect(BrewTestKit.SLOWNESS)).isNull();
    assertThat(bench.player.attributeValue(Attributes.JUMP_STRENGTH)).isCloseTo(JUMP, within(1.0E-9D));
  }
}
