package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Chronos, first ability: Wound Clock ramps every struck creature in your Frozen Moment field. */
class WoundClockTest {
  private static final Id AMETHYST_SHARD = Id.minecraft("amethyst_shard");
  private static final double FIELD_X = 0.5D;
  private static final double FIELD_Z = 6.5D;

  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;
  private WoundClock clock;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "chronos", SkillChronos.class);
    hunter.mutateOnly();
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 3);
    hunter.bench.upgrade("chronos", FrozenMoment.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  private void learn(int level) {
    hunter.relearn(AbilitySlot.FIRST, level);
    clock = (WoundClock) hunter.bench.kit.adaptation("hunter", "chronos", AbilitySlot.FIRST).getSignature();
  }

  @Test
  void aStruckCreatureInTheFieldGainsAStackEachSecond() {
    learn(1);
    throwShard();
    HunterMob zombie = hunter.zombie(FIELD_X, FIELD_Z);
    hunter.hit(zombie, 1D);
    assertThat(stacks(zombie)).isEqualTo(2);

    pulse(zombie);
    pulse(zombie);

    assertThat(stacks(zombie)).isEqualTo(4);
  }

  @Test
  void bigGameGainsTwoStacksASecond() {
    learn(1);
    throwShard();
    HunterMob ravager = hunter.mob("ravager", FIELD_X, FIELD_Z, EntityTrait.MONSTER);
    hunter.hit(ravager, 1D);
    int before = stacks(ravager);

    pulse(ravager);

    assertThat(stacks(ravager)).isEqualTo(before + 2);
  }

  @Test
  void theRampStopsAtTheCap() {
    learn(1);
    throwShard();
    HunterMob zombie = hunter.zombie(FIELD_X, FIELD_Z);
    hunter.hit(zombie, 1D);

    for (int second = 0; second < 20; second++) {
      pulse(zombie);
    }

    assertThat(stacks(zombie)).isEqualTo(apex.getRampCap(3));
  }

  @Test
  void eachCreatureKeepsItsOwnCountAcrossASwitch() {
    learn(1);
    throwShard();
    HunterMob first = hunter.zombie(FIELD_X, FIELD_Z);
    HunterMob second = hunter.zombie(FIELD_X + 1D, FIELD_Z);
    hunter.hit(first, 1D);
    hunter.hit(second, 1D);

    pulse(first, second);
    pulse(first, second);
    hunter.hit(first, 1D);

    assertThat(stacks(first)).isEqualTo(4);
  }

  @Test
  void anUnstruckCreatureGainsNothing() {
    learn(1);
    throwShard();
    HunterMob struck = hunter.zombie(FIELD_X, FIELD_Z);
    HunterMob untouched = hunter.zombie(FIELD_X + 1D, FIELD_Z);
    hunter.hit(struck, 1D);
    List<AdaptEffectEvent> hands = hunter.cues(HunterPairCues.WOUND_CLOCK);

    pulse(struck, untouched);
    hunter.hit(untouched, 1D);

    assertThat(hands).hasSize(1);
    assertThat(stacks(untouched)).isEqualTo(2);
  }

  @Test
  void aHitWithoutYourOwnFieldCountsOneAndStartsNoClock() {
    learn(3);
    HunterMob zombie = hunter.zombie(FIELD_X, FIELD_Z);
    hunter.hit(zombie, 1D);

    pulse(zombie);

    assertThat(stacks(zombie)).isEqualTo(1);
  }

  @Test
  void stacksHoldAfterTheFieldClosesForLongerAtHigherLevels() {
    assertThat(heldAfterClose(1)).isEqualTo(2);
    hunter.close();
    start();
    assertThat(heldAfterClose(3)).isEqualTo(3);
  }

  @Test
  void aPlayerInTheFieldGainsAtMostTwoAndNoDoubledHits() {
    learn(1);
    throwShard();
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, FIELD_X,
        SignatureBench.Y, FIELD_Z)));
    hunter.bench.platform.host().track(rival);
    hunter.hit(rival, 1D);
    assertThat(stacks(rival)).isEqualTo(1);

    for (int second = 0; second < 4; second++) {
      pulse(rival);
    }

    assertThat(stacks(rival)).isEqualTo(3);
  }

  @Test
  void theClockCountsAtMostSixteenCreatures() {
    learn(1);
    throwShard();
    List<LivingRef> pack = new ArrayList<>();
    for (int i = 0; i < 17; i++) {
      HunterMob zombie = hunter.zombie(FIELD_X - 4D + (i % 6), FIELD_Z - 2D + (i / 6));
      hunter.hit(zombie, 1D);
      pack.add(zombie);
    }
    List<AdaptEffectEvent> hands = hunter.cues(HunterPairCues.WOUND_CLOCK);

    clock.field.tick(hunter.bench.player, center(), 8D, pack);

    assertThat(hands).hasSize(16);
  }

  /** Strikes two creatures, pulses once, closes the field and strikes the first again; its stacks after that hit. */
  private int heldAfterClose(int level) {
    learn(level);
    clock.getConfig().holdAfterMillisByLevel = new long[]{0L, 0L, 60_000L};
    throwShard();
    HunterMob first = hunter.zombie(FIELD_X, FIELD_Z);
    HunterMob second = hunter.zombie(FIELD_X + 1D, FIELD_Z);
    hunter.hit(first, 1D);
    hunter.hit(second, 1D);
    pulse(first, second);
    clock.field.closed(hunter.bench.player);
    hunter.hit(first, 1D);
    return stacks(first);
  }

  private void pulse(LivingRef... inside) {
    clock.field.tick(hunter.bench.player, center(), 8D, List.of(inside));
  }

  private int stacks(FakeLiving target) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), target.uuid(), apex.getDecayMillis(),
        System.currentTimeMillis());
  }

  private Loc center() {
    return new Loc(hunter.bench.world, FIELD_X, SignatureBench.Y, FIELD_Z);
  }

  /** A shard thrown at a block the way the player throws it, opening a field there. */
  private void throwShard() {
    hunter.bench.player.setSneaking(true);
    hunter.bench.player.holding(new FakeItem(AMETHYST_SHARD, 4));
    hunter.bench.adapt.post(new PlayerInteractEvent(hunter.bench.player, InteractAction.RIGHT_CLICK_AIR,
        Hand.MAIN_HAND, hunter.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY,
        UseResult.DEFAULT));
    FakeProjectile shard = hunter.bench.player.launched().getLast();
    shard.teleport(new Loc(hunter.bench.world, FIELD_X, SignatureBench.Y, FIELD_Z), TeleportCause.PLUGIN);
    hunter.bench.world.set((int) Math.floor(FIELD_X), SignatureBench.Y - 1, (int) Math.floor(FIELD_Z), "stone");
    hunter.bench.adapt.post(new ProjectileHitEvent(shard, null, hunter.bench.world.blockAt((int) Math.floor(FIELD_X),
        SignatureBench.Y - 1, (int) Math.floor(FIELD_Z)), BlockFace.UP));
    hunter.bench.player.setSneaking(false);
    hunter.bench.player.holding(FakeItem.empty());
  }
}
