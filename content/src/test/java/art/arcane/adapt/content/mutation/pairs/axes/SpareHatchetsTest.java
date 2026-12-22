package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Crafting, second ability: Spare Hatchets turns logs into thrown spares while the real axe is away. */
class SpareHatchetsTest {
  private static final Id OAK_LOG = Id.minecraft("oak_log");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillCrafting.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 12.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aSpareFliesOnlyWhileTheRealAxeIsAway() {
    ability(1);
    logs(5);
    axes.bench.player.holding(FakeItem.of("stick"));

    click();

    assertThat(flying()).isEmpty();
    assertThat(logCount()).isEqualTo(5);

    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    assertThat(axes.worldsplitterThrow()).isNotNull();
    axes.bench.advance(2);
    click();

    assertThat(flying()).hasSize(2);
  }

  @Test
  void aSpareSpendsOneLogFromTheInventory() {
    ability(1);
    logs(5);
    throwReal();

    click();

    assertThat(logCount()).isEqualTo(4);
  }

  @Test
  void noLogMeansNoSpare() {
    ability(1);
    throwReal();

    click();

    assertThat(flying()).hasSize(1);
  }

  @Test
  void anyKindOfLogWorks() {
    ability(1);
    axes.bench.player.inventory().addItem(FakeItem.of("birch_log"));
    throwReal();

    click();

    assertThat(flying()).hasSize(2);
    assertThat(axes.bench.count(Id.minecraft("birch_log"))).isZero();
  }

  @Test
  void aSpareNeverDropsOrComesBack() {
    ability(1);
    logs(3);
    throwReal();
    click();
    ProjectileRef spare = flying().get(1);
    UUID id = spare.uuid();

    spare.teleport(new Loc(axes.bench.world, 0.5D, 61D, 12.5D), null);
    axes.land(spare, zombie);
    axes.bench.advance(40);

    assertThat(zombie.damageTaken()).isPositive();
    assertThat(axes.bench.count(Id.minecraft("wooden_axe"))).isZero();
    assertThat(AxeThrow.smashScale(id)).isEqualTo(1D);
  }

  @Test
  void sparesInTheAirAreCappedByLevel() {
    ability(1);
    noCooldown();
    logs(9);
    throwReal();

    click();
    axes.bench.advance(20);
    click();

    assertThat(flying()).hasSize(2);
    assertThat(logCount()).isEqualTo(8);
  }

  @Test
  void theTopLevelKeepsThreeInTheAir() {
    ability(3);
    noCooldown();
    logs(9);
    throwReal();

    for (int i = 0; i < 4; i++) {
      click();
      axes.bench.advance(2);
    }

    assertThat(flying()).hasSize(4);
    assertThat(logCount()).isEqualTo(6);
  }

  @Test
  void aSecondSpareWithinThreeQuartersOfASecondIsIgnored() {
    ability(3);
    logs(9);
    throwReal();

    click();
    click();

    assertThat(flying()).hasSize(2);
    assertThat(logCount()).isEqualTo(8);
    assertThat(handler().cooldownMillis(1)).isEqualTo(750L);
  }

  @Test
  void aSpareDealsTheLevelShareOfTheAxesDamage() {
    ability(1);
    logs(3);
    throwReal();
    click();

    assertThat(AxeThrow.smashScale(flying().get(1).uuid())).isEqualTo(0.6D * 9D / 7D);
  }

  @Test
  void sharpnessOnTheAxeAddsToTheSpare() {
    ability(3);
    logs(3);
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250).enchant("sharpness", 3));
    throwReal();
    click();

    assertThat(AxeThrow.smashScale(flying().get(1).uuid())).isEqualTo(1D * (9D + 2D) / 7D);
  }

  @Test
  void aSpareThrowFormsAndCrumblesWithItsOwnCue() {
    ability(1);
    logs(3);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_SPARE_HATCHET);
    throwReal();
    click();
    ProjectileRef spare = flying().get(1);
    spare.teleport(new Loc(axes.bench.world, 0.5D, 61D, 12.5D), null);
    axes.land(spare, zombie);

    assertThat(cues).hasSize(2);
    assertThat(cues.get(0).args().flag("crumble")).isFalse();
    assertThat(cues.get(1).args().flag("crumble")).isTrue();
  }

  @Test
  void withoutTheAbilityNothingFlies() {
    axes.bench.kit.mutate("axes", "crafting");
    axes.bench.upgrade("axes", Worldsplitter.class, 1);
    logs(3);
    throwReal();

    click();

    assertThat(flying()).hasSize(1);
    assertThat(logCount()).isEqualTo(3);
  }

  private void ability(int level) {
    axes.bench.ability("axes", "crafting", AbilitySlot.SECOND, level);
    axes.bench.upgrade("axes", Worldsplitter.class, 1);
  }

  private SpareHatchets handler() {
    return axes.bench.handler("axes", "crafting", AbilitySlot.SECOND, SpareHatchets.class);
  }

  private void noCooldown() {
    handler().getConfig().spacingMillis = 0L;
  }

  private void logs(int amount) {
    axes.bench.player.inventory().addItem(FakeItem.of("oak_log").copyWithAmount(amount));
  }

  private int logCount() {
    return axes.bench.count(OAK_LOG);
  }

  private void throwReal() {
    assertThat(axes.worldsplitterThrow()).isNotNull();
    axes.bench.advance(2);
  }

  private void click() {
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, (Vec3) null, UseResult.DENY, UseResult.DEFAULT));
  }

  private List<ProjectileRef> flying() {
    List<ProjectileRef> balls = new ArrayList<>();
    for (EntityRef entity : axes.bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && ball.isValid() && axes.bench.player.uuid().equals(ball.shooterId())) {
        balls.add(ball);
      }
    }
    return balls;
  }
}
