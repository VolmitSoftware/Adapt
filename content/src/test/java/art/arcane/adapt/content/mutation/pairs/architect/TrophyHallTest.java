package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.HangingBreakByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Hunter, second ability: Trophy Hall turns framed heads and drops in your own room into species bonuses. */
class TrophyHallTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ArchitectRig rig;
  private OwnedWorld owned;
  private TrophyHall hall;
  private int next;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "hunter", SkillHunter.class);
    owned = new OwnedWorld();
  }

  @AfterEach
  void stop() {
    owned.close();
    rig.close();
  }

  /** A 3 by 3 room, 4 high, closed all round; its blocks are yours when {@code mine}. */
  private void room(boolean mine) {
    for (int x = 9; x <= 13; x++) {
      for (int z = 9; z <= 13; z++) {
        for (int y = Y - 1; y <= Y + 4; y++) {
          boolean inside = x >= 10 && x <= 12 && z >= 10 && z <= 12 && y >= Y && y <= Y + 3;
          if (!inside) {
            rig.bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("stone"));
            if (mine) {
              owned.own(rig.bench.world.blockAt(x, y, z), rig.bench.player);
            }
          }
        }
      }
    }
  }

  private TrophyHall learn(int level) {
    hall = rig.learn(AbilitySlot.SECOND, level, TrophyHall.class);
    return hall;
  }

  private FakeEntity frame(double x, double z) {
    FakeEntity frame = new FakeEntity(Id.minecraft("item_frame"), new Loc(rig.bench.world, x, Y, z));
    frame.trait(EntityTrait.ITEM_FRAME);
    rig.bench.world.add(frame);
    rig.bench.platform.host().track(frame);
    return frame;
  }

  /** The next free cell inside the room. */
  private FakeEntity cell() {
    int index = next++;
    return frame(10.5D + index % 3, 10.5D + index / 3);
  }

  /** Right clicks the frame holding {@code item}; the stack shrinks by one as a frame takes it when {@code spent}. */
  private void mount(FakeEntity frame, String item, boolean spent) {
    FakeItem stack = FakeItem.of(item);
    stack.setAmount(2);
    rig.bench.player.holding(stack);
    rig.bench.adapt.post(new PlayerInteractEntityEvent(rig.bench.player, frame, Hand.MAIN_HAND, Vec3.ZERO));
    FakeItem after = FakeItem.of(item);
    after.setAmount(spent ? 1 : 2);
    rig.bench.player.holding(after);
    rig.bench.advance(3);
  }

  private FakeLiving mob(String type) {
    FakeLiving mob = new FakeLiving(Id.minecraft(type), new Loc(rig.bench.world, 0.5D, Y, 20.5D));
    mob.trait(EntityTrait.ENEMY);
    rig.bench.world.add(mob);
    rig.bench.platform.host().track(mob);
    return mob;
  }

  private double dealt(EntityRef victim) {
    return rig.bench.adapt.post(new EntityDamageByEntityEvent(victim, rig.bench.player, rig.bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 10D, false, FinalDamage.IDENTITY)).damage();
  }

  private double taken(FakeLiving attacker) {
    return rig.bench.adapt.post(new EntityDamageByEntityEvent(rig.bench.player, attacker, attacker,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY)).damage();
  }

  @Test
  void aDropFramedInYourOwnRoomBuffsThatSpeciesBothWays() {
    room(true);
    learn(1);
    FakeLiving skeleton = mob("skeleton");

    mount(cell(), "bone", true);

    assertThat(dealt(skeleton)).isEqualTo(11D);
    assertThat(taken(skeleton)).isEqualTo(9D);
    assertThat(dealt(mob("zombie"))).isEqualTo(10D);
  }

  @Test
  void aFrameOutsideAnyRoomCountsForNothing() {
    room(true);
    learn(1);

    mount(frame(30.5D, 30.5D), "bone", true);

    assertThat(dealt(mob("skeleton"))).isEqualTo(10D);
  }

  @Test
  void aRoomYouDidNotBuildCountsForNothing() {
    room(false);
    learn(1);

    mount(cell(), "bone", true);

    assertThat(dealt(mob("skeleton"))).isEqualTo(10D);
  }

  @Test
  void aStackTheFrameDidNotTakeIsNoTrophy() {
    room(true);
    learn(1);

    mount(cell(), "bone", false);

    assertThat(dealt(mob("skeleton"))).isEqualTo(10D);
  }

  @Test
  void aHeadCountsDouble() {
    room(true);
    learn(1);

    mount(cell(), "skeleton_skull", true);

    assertThat(dealt(mob("skeleton"))).isEqualTo(12D);
  }

  @Test
  void dropsAndKinMapToTheirSpecies() {
    room(true);
    learn(1);

    mount(cell(), "rotten_flesh", true);
    mount(cell(), "stick", true);

    assertThat(dealt(mob("zombie"))).isEqualTo(11D);
    assertThat(dealt(mob("husk"))).isEqualTo(11D);
    assertThat(dealt(mob("cow"))).isEqualTo(10D);
  }

  @Test
  void theBonusGrowsWithTheLevel() {
    room(true);
    learn(3);

    mount(cell(), "bone", true);

    assertThat(dealt(mob("skeleton"))).isEqualTo(12D);
  }

  @Test
  void onlyTheFirstSixSpeciesCountAtLevelOne() {
    room(true);
    learn(1);
    String[] drops = {"bone", "rotten_flesh", "gunpowder", "spider_eye", "ender_pearl", "blaze_rod", "slime_ball"};
    for (String drop : drops) {
      mount(cell(), drop, true);
    }

    assertThat(dealt(mob("blaze"))).isEqualTo(11D);
    assertThat(dealt(mob("slime"))).isEqualTo(10D);
  }

  @Test
  void aFrameBrokenTakesItsTrophyWithIt() {
    room(true);
    learn(1);
    FakeEntity frame = cell();
    mount(frame, "bone", true);
    assertThat(dealt(mob("skeleton"))).isEqualTo(11D);

    rig.bench.adapt.post(new HangingBreakByEntityEvent(frame, rig.bench.player));

    assertThat(dealt(mob("skeleton"))).isEqualTo(10D);
  }

  @Test
  void aFrameThatVanishesIsCaughtOnTheNextCheck() {
    room(true);
    learn(1);
    FakeEntity frame = cell();
    mount(frame, "bone", true);
    frame.remove();

    hall.onTick();
    rig.bench.advance(3);

    assertThat(dealt(mob("skeleton"))).isEqualTo(10D);
  }

  @Test
  void trophiesSurviveARestart() {
    room(true);
    learn(1);
    mount(cell(), "bone", true);

    rig.bench.restart();

    assertThat(dealt(mob("skeleton"))).isEqualTo(11D);
  }
}
