package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsHamstring;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Stealth, second ability: Hamstring Fade loses a hamstrung hunter once you sneak away. */
class HamstringFadeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillStealth.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakingFourBlocksFromAHamstrungMobLosesItAtTheFirstLevel() {
    learn(1);
    TargetingMob zombie = hamstrung();

    sneakTo(5.5D);

    assertThat(zombie.target()).isNull();
    assertThat(bench.adapt.post(new EntityTargetEvent(zombie, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER))
        .isCancelled()).isTrue();
  }

  @Test
  void theTopLevelLosesItSooner() {
    learn(3);
    TargetingMob zombie = hamstrung();

    sneakTo(2.5D);

    assertThat(zombie.target()).isNull();
  }

  @Test
  void theFirstLevelNeedsTheFullDistance() {
    learn(1);
    TargetingMob zombie = hamstrung();

    sneakTo(3.5D);

    assertThat(zombie.target()).isSameAs(bench.player);
  }

  @Test
  void walkingAwayUprightKeepsTheHunt() {
    learn(3);
    TargetingMob zombie = hamstrung();
    bench.player.setSneaking(false);

    Loc from = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, from.add(-5D, 0D, 0D)));

    assertThat(zombie.target()).isSameAs(bench.player);
  }

  @Test
  void aMobThatWasNotFleeingIsNotHamstrungAndKeepsTheHunt() {
    learn(3);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);
    bench.kit.hit(bench.player, zombie, 2D, false);
    zombie.setTarget(bench.player);

    sneakTo(5.5D);

    assertThat(zombie.target()).isSameAs(bench.player);
  }

  private TargetingMob hamstrung() {
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);
    zombie.setVelocity(new Vec3(0.4D, 0D, 0D));
    bench.kit.hit(bench.player, zombie, 2D, false);
    zombie.setTarget(bench.player);
    return zombie;
  }

  private void sneakTo(double distance) {
    bench.player.setSneaking(true);
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, new Loc(bench.world, 1.5D - distance, SignatureBench.Y, 0.5D)));
  }

  private void learn(int level) {
    bench.ability("swords", "stealth", AbilitySlot.SECOND, level);
    assertThat(bench.handler("swords", "stealth", AbilitySlot.SECOND, HamstringFade.class)).isNotNull();
    TargetingMob.swordsOriginal(bench, SwordsHamstring.class, 1);
  }
}
