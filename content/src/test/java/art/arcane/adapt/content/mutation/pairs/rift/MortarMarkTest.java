package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.util.common.input.ReportedJumps;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Architect, second ability: Mortar Mark turns a Brickbat hit into a Phase Step swap tag. */
class MortarMarkTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private SignatureBench bench;
  private ArchitectBrickbat brickbat;
  private PhaseStep phase;
  private Loc origin;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillArchitect.class));
    RiftArrivalMoves.floor(bench);
    origin = bench.player.location();
  }

  @AfterEach
  void stop() {
    ReportedJumps.reporting(bench.player.uuid(), false);
    bench.close();
  }

  @Test
  void aBrickbatHitTagsTheCreatureForPhaseStep() {
    learn(1, 2);
    LivingRef zombie = zombie(6.5D);

    throwAt(zombie);

    PhaseStep.Tag tag = phase.tagged(bench.player);
    assertThat(tag).isNotNull();
    assertThat(tag.target().uuid()).isEqualTo(zombie.uuid());
    assertThat(tag.source()).isEqualTo(bench.handler("rift", "architect", AbilitySlot.SECOND, MortarMark.class).getId());
  }

  @Test
  void theNextBlinkSwapsSlowsTheMobAndBringsTheBrickBackOnce() {
    learn(1, 2);
    LivingRef zombie = zombie(6.5D);
    throwAt(zombie);
    assertThat(held(STONE)).as("the brick left the hand").isZero();

    doubleJump();
    bench.advance(10);

    assertThat(zombie.location().distance(origin)).isLessThan(0.5D);
    assertThat(bench.player.location().x()).isCloseTo(6.5D, within(0.5D));
    assertThat(zombie.effect(SLOWNESS)).isNotNull();
    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(30);
    assertThat(held(STONE)).as("brick returned once").isEqualTo(1);
    assertThat(drops(STONE)).isZero();
  }

  @Test
  void theSecondLevelSwapsWithACreaturePastPhaseStepsOwnReach() {
    learn(2, 2);
    LivingRef zombie = zombie(48.5D);
    throwAt(zombie);

    doubleJump();
    bench.advance(10);

    assertThat(zombie.location().distance(origin)).isLessThan(0.5D);
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isEqualTo(40);
  }

  @Test
  void theFirstLevelAddsNoReachSoTheFarCreatureStays() {
    learn(1, 2);
    LivingRef zombie = zombie(48.5D);
    throwAt(zombie);

    doubleJump();
    bench.advance(10);

    assertThat(zombie.location().x()).isCloseTo(48.5D, within(0.01D));
  }

  @Test
  void phaseStepBelowLevelTwoGivesNoTag() {
    learn(3, 1);
    throwAt(zombie(6.5D));

    assertThat(phase.tagged(bench.player)).isNull();
  }

  @Test
  void aClaimThatRefusesTheTargetRefusesTheTagAndTheSwap() {
    learn(3, 2);
    LivingRef zombie = zombie(6.5D);
    try (ClaimPast ignored = ClaimPast.open(5D, ProtectionCheck.INTERACT)) {
      throwAt(zombie);
      assertThat(phase.tagged(bench.player)).isNull();
      doubleJump();
      bench.advance(10);
    }

    assertThat(zombie.location().x()).isCloseTo(6.5D, within(0.01D));
  }

  /**
   * The test player takes Brickbat damage without posting the damage event a server posts, so Brickbat never reports
   * the hit; the tag goes in under Mortar Mark's source as the hit would place it.
   */
  @Test
  void playersAreTaggedOnlyUnderLevelThreeRulesAndAreNeverSlowed() {
    learn(1, 2);
    Id source = bench.handler("rift", "architect", AbilitySlot.SECOND, MortarMark.class).getId();
    FakePlayer foe = bench.platform.player("Foe", 6.5D, SignatureBench.Y, 0.5D);
    assertThat(phase.tag(bench.player, foe, source, 30_000L)).as("Phase Step 2").isFalse();

    bench.upgrade("rift", PhaseStep.class, 3);
    assertThat(phase.tag(bench.player, foe, source, 30_000L)).as("Phase Step 3").isTrue();
    doubleJump();
    bench.advance(10);

    assertThat(foe.location().distance(origin)).isLessThan(0.5D);
    assertThat(foe.effect(SLOWNESS)).isNull();
  }

  @Test
  void withoutTheAbilityABrickbatHitTagsNothing() {
    bench.kit.mutate("rift", "architect");
    brickbat();
    phase = bench.upgrade("rift", PhaseStep.class, 2);

    throwAt(zombie(6.5D));

    assertThat(phase.tagged(bench.player)).isNull();
  }

  private void learn(int level, int phaseStep) {
    bench.ability("rift", "architect", AbilitySlot.SECOND, level);
    assertThat(bench.handler("rift", "architect", AbilitySlot.SECOND, MortarMark.class)).isNotNull();
    brickbat();
    phase = bench.upgrade("rift", PhaseStep.class, phaseStep);
  }

  private void brickbat() {
    for (Adaptation<?> adaptation : bench.registry.getSkill("architect").getAdaptations()) {
      if (adaptation instanceof ArchitectBrickbat found) {
        brickbat = found;
        bench.profile.getData().getSkillLine("architect").setAdaptation(found, 3);
      }
    }
  }

  private LivingRef zombie(double x) {
    StruckMob zombie = new StruckMob(bench, new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    bench.world.add(zombie);
    bench.platform.host().track(zombie);
    return zombie;
  }

  /** One spent brick from the inventory at {@code target}, landed. */
  private void throwAt(LivingRef target) {
    bench.player.inventory().addItem(FakeItem.of("stone"));
    assertThat(ArchitectBrickbat.launch(bench.player, FakeItem.of("stone"), target, 1D, true)).isTrue();
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && SNOWBALL.equals(ball.type()) && ball.isValid()) {
        bench.adapt.post(new ProjectileHitEvent(ball, target, null, null));
      }
    }
    bench.advance(20);
  }

  private void doubleJump() {
    ReportedJumps.reporting(bench.player.uuid(), true);
    bench.player.setOnGround(true);
    move();
    bench.player.setOnGround(false);
    press();
    press();
    bench.advance(1);
  }

  private void press() {
    ReportedJumps.report(bench.player.uuid(), true);
    ReportedJumps.report(bench.player.uuid(), false);
    move();
  }

  private void move() {
    bench.adapt.post(new PlayerMoveEvent(bench.player, bench.player.location(), bench.player.location()));
  }

  private int held(Id type) {
    int count = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }

  private int drops(Id type) {
    int count = 0;
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ItemEntityRef drop && drop.isValid() && drop.item() != null
          && type.equals(drop.item().type())) {
        count += drop.item().amount();
      }
    }
    return count;
  }

  /** A mob that, like a server, posts the damage event of a player's hit through Adapt before taking it. */
  private static final class StruckMob extends FakeMob {
    private final SignatureBench bench;

    private StruckMob(SignatureBench bench, Loc at) {
      super(Id.minecraft("zombie"), at);
      this.bench = bench;
    }

    @Override
    public void damage(double amount, EntityRef source) {
      if (!(source instanceof PlayerRef)) {
        super.damage(amount, source);
        return;
      }
      EntityDamageByEntityEvent event = bench.adapt.post(new EntityDamageByEntityEvent(this, source, source,
          DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), amount, false, FinalDamage.IDENTITY));
      if (!event.isCancelled()) {
        super.damage(event.damage(), source);
      }
    }
  }
}
