package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Axes, second ability: Marking Throw opens the hunt with a thrown axe. */
class MarkingThrowTest {
  private static final Id SNOWBALL = Id.minecraft("snowball");

  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;
  private Worldsplitter splitter;
  private SunderingCleave cleave;
  private List<AdaptEffectEvent> cues;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "axes", SkillAxes.class);
    cues = hunter.cues(HunterPairCues.MARKING_THROW);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  private void learn(int level) {
    hunter.learn(AbilitySlot.SECOND, level);
    splitter = hunter.bench.upgrade("axes", Worldsplitter.class, 1);
    cleave = hunter.bench.upgrade("axes", SunderingCleave.class, 1);
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 3);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  private int stacks(HunterMob mob, long at) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), mob.uuid(), apex.getDecayMillis(), at);
  }

  private int max() {
    return cleave.getMaxStacks(cleave.getActiveLevel(hunter.bench.player));
  }

  private ProjectileRef throwAxe() {
    List<EntityRef> before = new ArrayList<>(hunter.bench.world.entities());
    hunter.bench.player.holding(FakeItem.tool("iron_axe", 250));
    hunter.bench.adapt.post(new PlayerInteractEvent(hunter.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        hunter.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    ProjectileRef found = null;
    for (EntityRef entity : hunter.bench.world.entities()) {
      if (entity instanceof ProjectileRef projectile && projectile.isValid() && SNOWBALL.equals(projectile.type())
          && !before.contains(entity)) {
        found = projectile;
      }
    }
    assertThat(found).as("a thrown axe").isNotNull();
    return found;
  }

  private void hit(ProjectileRef axe, HunterMob target) {
    hunter.bench.adapt.post(new ProjectileHitEvent(axe, target, null, null));
    hunter.bench.advance(2);
  }

  @Test
  void aThrownAxeHitMarksTrailsAndFullyShredsAtLevelOne() {
    learn(1);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);

    hit(throwAxe(), zombie);

    assertThat(stacks(zombie, System.currentTimeMillis())).isEqualTo(3);
    assertThat(HunterKit.trailed(hunter.bench.player, zombie)).isTrue();
    assertThat(cleave.stacks(hunter.bench.player, zombie)).isEqualTo(max());
    assertThat(cues).hasSize(1);
  }

  @Test
  void theLevelRaisesTheStacks() {
    learn(3);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);

    hit(throwAxe(), zombie);

    assertThat(stacks(zombie, System.currentTimeMillis())).isEqualTo(5);
  }

  @Test
  void aMissGrantsNothing() {
    learn(3);
    HunterMob zombie = hunter.zombie(4.5D, 6.5D);

    hunter.bench.adapt.post(new ProjectileHitEvent(throwAxe(), null,
        hunter.bench.world.blockAt(0, SignatureBench.Y, 8), null));
    hunter.bench.advance(2);

    assertThat(stacks(zombie, System.currentTimeMillis())).isZero();
    assertThat(HunterKit.trailed(hunter.bench.player, zombie)).isFalse();
    assertThat(cues).isEmpty();
  }

  @Test
  void theGrantWaitsOutItsCooldown() {
    learn(1);
    MarkingThrow marking = hunter.bench.handler("hunter", "axes", AbilitySlot.SECOND, MarkingThrow.class);
    hit(throwAxe(), hunter.zombie(0.5D, 6.5D));
    splitter.clearCooldown(hunter.bench.player);
    HunterMob second = hunter.zombie(-1.5D, 6.5D);

    hit(throwAxe(), second);

    assertThat(hunter.bench.ready(marking)).isFalse();
    assertThat(cues).hasSize(1);
    assertThat(cleave.stacks(hunter.bench.player, second)).isLessThan(max());
    assertThat(marking.cooldownMillis(1)).isEqualTo(6_000L);
    assertThat(marking.cooldownMillis(3)).isEqualTo(4_000L);
  }

  @Test
  void theStacksLapseWithoutAMeleeHitInTheWindow() {
    learn(1);
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);

    hit(throwAxe(), zombie);
    long now = System.currentTimeMillis();

    assertThat(stacks(zombie, now + apex.getDecayMillis() - 100L)).isEqualTo(3);
    assertThat(stacks(zombie, now + apex.getDecayMillis() + 100L)).isZero();
  }

  @Test
  void aMeleeHitInsideTheWindowContinuesTheRamp() {
    learn(1);
    HunterMob zombie = hunter.zombie(0.5D, 2.0D);
    hit(throwAxe(), zombie);
    hunter.bench.player.holding(FakeItem.tool("iron_axe", 250));

    hunter.hit(zombie, 4D);

    assertThat(stacks(zombie, System.currentTimeMillis())).isEqualTo(4);
  }
}
