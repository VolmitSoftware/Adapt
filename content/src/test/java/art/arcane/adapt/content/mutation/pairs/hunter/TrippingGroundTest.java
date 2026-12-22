package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Excavation, third ability: Tripping Ground holds the creatures you hunt while Earth Mover throws the rest. */
class TrippingGroundTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;
  private TrippingGround tripping;
  private List<AdaptEffectEvent> cues;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "excavation", SkillExcavation.class);
    hunter.bench.player.holding(FakeItem.tool("iron_shovel", 250));
    cues = hunter.cues(HunterPairCues.TRIPPING_GROUND);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  private void learn(int level) {
    hunter.parent("excavation", ExcavationEarthMover.ID, ExcavationEarthMover.class, 5);
    hunter.learn(AbilitySlot.THIRD, level);
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 3);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    tripping = hunter.bench.handler("hunter", "excavation", AbilitySlot.THIRD, TrippingGround.class);
  }

  private void quarry(HunterMob mob, int stacks) {
    HunterRamp.raise(hunter.bench.player, mob, stacks);
  }

  private int stacks(HunterMob mob) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), mob.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }

  private void wave() {
    hunter.bench.player.setSneaking(true);
    hunter.bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerInteractEvent(hunter.bench.player,
        art.arcane.adapt.platform.event.player.InteractAction.RIGHT_CLICK_AIR, art.arcane.adapt.platform.entity.Hand.MAIN_HAND,
        hunter.bench.player.inventory().mainHand(), null, null, null, art.arcane.adapt.platform.event.player.UseResult.DENY,
        art.arcane.adapt.platform.event.player.UseResult.DEFAULT));
    hunter.bench.advance(3);
  }

  private double push(HunterMob mob) {
    return Math.hypot(mob.velocity().x(), mob.velocity().z());
  }

  @Test
  void theQuarryIsHeldNotThrownWhileTheRestOfThePackIsPushedAtLevelOne() {
    learn(1);
    HunterMob quarry = hunter.zombie(0.5D, 3.5D);
    HunterMob pack = hunter.zombie(-1.5D, 3.5D);
    quarry(quarry, 2);
    int before = stacks(quarry);

    wave();

    assertThat(push(quarry)).isZero();
    assertThat(push(pack)).isGreaterThan(0D);
    assertThat(Roots.dazed(quarry)).isTrue();
    assertThat(stacks(quarry)).isEqualTo(before + 2);
    assertThat(stacks(pack)).isZero();
    assertThat(cues).hasSize(1);
  }

  @Test
  void theHoldDoublesTheSlowOnTheQuarryOnly() {
    learn(1);
    HunterMob quarry = hunter.zombie(0.5D, 3.5D);
    HunterMob pack = hunter.zombie(-1.5D, 3.5D);
    quarry(quarry, 2);

    wave();

    assertThat(quarry.effect(SLOWNESS).durationTicks()).isEqualTo(pack.effect(SLOWNESS).durationTicks() * 2);
  }

  @Test
  void theLevelLengthensTheHoldAndAddsStacks() {
    learn(3);
    HunterMob quarry = hunter.zombie(0.5D, 3.5D);
    quarry(quarry, 2);
    int before = stacks(quarry);

    wave();
    assertThat(stacks(quarry)).isEqualTo(before + 4);
    hunter.bench.advance(25);
    assertThat(Roots.dazed(quarry)).isTrue();
    hunter.bench.advance(25);
    assertThat(Roots.dazed(quarry)).isFalse();
    assertThat(tripping.getConfig().tripTicksByLevel[2]).isEqualTo(40);
  }

  @Test
  void aCreatureIsTrippedOnceEverySixSeconds() {
    learn(1);
    HunterMob quarry = hunter.zombie(0.5D, 3.5D);
    quarry(quarry, 2);
    wave();
    int after = stacks(quarry);

    hunter.bench.advance(40);
    wave();

    assertThat(stacks(quarry)).isEqualTo(after);
    assertThat(cues).hasSize(1);
  }

  @Test
  void atMostThreeQuarryAreHeldInOneWave() {
    learn(1);
    List<HunterMob> mobs = List.of(hunter.zombie(0.5D, 3.5D), hunter.zombie(1.5D, 3.5D), hunter.zombie(-0.5D, 3.5D),
        hunter.zombie(-1.5D, 3.5D));
    mobs.forEach((HunterMob mob) -> HunterKit.stalkers(hunter.bench.player).refresh(hunter.bench.player, mob));

    wave();

    long held = mobs.stream().filter((HunterMob mob) -> push(mob) == 0D).count();
    assertThat(held).isEqualTo(3L);
  }

  @Test
  void aBossGetsTheStacksButIsNeverHeld() {
    learn(1);
    HunterMob warden = hunter.mob("warden", 0.5D, 3.5D, art.arcane.adapt.platform.entity.EntityTrait.MONSTER,
        art.arcane.adapt.platform.entity.EntityTrait.ENEMY);
    quarry(warden, 2);
    int before = stacks(warden);

    wave();

    assertThat(Roots.dazed(warden)).isFalse();
    assertThat(stacks(warden)).isEqualTo(before + 2);
  }

  @Test
  void aPlayerQuarryIsSparedTheThrowButNeverHeldOrRamped() {
    learn(1);
    art.arcane.adapt.testkit.FakePlayer rival = new art.arcane.adapt.testkit.FakePlayer(
        "Rival", new Loc(hunter.bench.world, 0.5D, 61D, 3.5D));
    hunter.bench.world.add(rival);
    hunter.bench.platform.host().track(rival);
    HunterRamp.raise(hunter.bench.player, rival, 2);
    int before = apex.ramps.stacks(hunter.bench.player.uuid(), rival.uuid(), apex.getDecayMillis(), System.currentTimeMillis());

    assertThat(tripping.choose(hunter.bench.player, rival)).isEqualTo(ExcavationEarthMover.WaveHit.HOLD);

    assertThat(Roots.dazed(rival)).isFalse();
    assertThat(apex.ramps.stacks(hunter.bench.player.uuid(), rival.uuid(), apex.getDecayMillis(), System.currentTimeMillis()))
        .isEqualTo(before);
  }

  @Test
  void aWaveWithoutTheAbilityPushesTheQuarry() {
    learn(1);
    hunter.bench.player.setSneaking(true);
    HunterMob quarry = hunter.zombie(0.5D, 3.5D);
    hunter.relearn(AbilitySlot.THIRD, 0);

    wave();

    assertThat(push(quarry)).isGreaterThan(0D);
  }
}
