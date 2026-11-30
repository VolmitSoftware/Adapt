package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.adaptation.rift.upgraded.PocketRealm;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Swords, third ability: Bleeding Pull drags bled creatures toward you. */
class BleedingPullTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillSwords.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBledCreatureIsDraggedOneBlockAtTheFirstLevel() {
    BleedingPull pull = learn(1);
    bench.upgrade("swords", Witherblade.class, 1);
    FakeLiving zombie = bleed(6.5D);

    pulse(pull);

    assertThat(zombie.location().x()).isCloseTo(5.5D, within(1.0E-6D));
  }

  @Test
  void theTopLevelDragsTwoBlocks() {
    BleedingPull pull = learn(3);
    bench.upgrade("swords", Witherblade.class, 1);
    FakeLiving zombie = bleed(6.5D);

    pulse(pull);

    assertThat(zombie.location().x()).isCloseTo(4.5D, within(1.0E-6D));
  }

  @Test
  void aCreatureHitWithoutWitherbladeStaysPut() {
    BleedingPull pull = learn(3);
    FakeLiving zombie = bleed(6.5D);

    pulse(pull);

    assertThat(zombie.location().x()).isEqualTo(6.5D);
  }

  @Test
  void standingStillWithoutSneakingDragsNothing() {
    BleedingPull pull = learn(3);
    bench.upgrade("swords", Witherblade.class, 1);
    FakeLiving zombie = bleed(6.5D);

    pull.onTick();
    bench.advance(2);

    assertThat(zombie.location().x()).isEqualTo(6.5D);
  }

  private BleedingPull learn(int level) {
    bench.ability("rift", "swords", AbilitySlot.THIRD, level);
    bench.upgrade("rift", PocketRealm.class, 1);
    return bench.handler("rift", "swords", AbilitySlot.THIRD, BleedingPull.class);
  }

  private FakeLiving bleed(double x) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, 0.5D);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.kit.hit(bench.player, zombie, 1D, false);
    return zombie;
  }

  private void pulse(BleedingPull pull) {
    bench.player.setSneaking(true);
    pull.onTick();
    bench.advance(1);
  }
}
