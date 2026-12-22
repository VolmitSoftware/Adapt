package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.entity.LastDamage;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The pair-side hooks: gazing through walls at glowing creatures and payers that cancel a whole hit. */
class DiscoveryPairHooksTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    ResistCost.consumeFullBlock(bench.player);
    bench.close();
  }

  @Test
  void fieldNotesCreditThePlayerButNeverPetsOrPlayerVictims() {
    DiscoveryMob byHand = DiscoveryMob.zombie(bench, 2D, 2D);
    byHand.setKiller(bench.player);
    byHand.setLastDamage(hit(bench.player));
    DiscoveryMob byPet = DiscoveryMob.zombie(bench, 4D, 4D);
    byPet.setKiller(bench.player);
    byPet.setLastDamage(hit(DiscoveryMob.pet(bench, bench.player, 5D, 5D)));

    assertThat(SpeciesNotes.notedKiller(byHand)).isSameAs(bench.player);
    assertThat(SpeciesNotes.petKill(byHand)).isFalse();
    assertThat(SpeciesNotes.petKill(byPet)).isTrue();
    assertThat(SpeciesNotes.notedKiller(byPet)).isNull();
    assertThat(SpeciesNotes.attacker(bench.player)).isSameAs(bench.player);
    assertThat(SpeciesNotes.attacker(byHand)).isNull();
  }

  @Test
  void blocksAroundFindsMatchingBlocksNearestFirstWithinReach() {
    bench.world.set(new BlockPos(3, SignatureBench.Y, 0), FakeBlockState.of("suspicious_sand"));
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("suspicious_sand"));
    bench.world.set(new BlockPos(9, SignatureBench.Y, 0), FakeBlockState.of("suspicious_sand"));
    Loc center = new Loc(bench.world, 0.5D, SignatureBench.Y + 0.5D, 0.5D);
    Id sand = Id.minecraft("suspicious_sand");

    List<BlockRef> found = KeenEyeFinds.blocksAround(center, 4, 8, sand::equals);

    assertThat(found).extracting(BlockRef::x).containsExactly(1, 3);
    assertThat(KeenEyeFinds.blocksAround(center, 4, 1, sand::equals)).hasSize(1);
  }

  private static LastDamage hit(EntityRef damager) {
    return new LastDamage() {
      @Override
      public DamageCause cause() {
        return DamageCause.ENTITY_ATTACK;
      }

      @Override
      public EntityRef damager() {
        return damager;
      }

      @Override
      public double finalDamage() {
        return 4D;
      }
    };
  }

  @Test
  void aGazeReachesThroughAWallOnlyForACreatureThePredicateAccepts() {
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 0.5D, 6.5D);
    wall();
    GazeTimer gaze = new GazeTimer();

    assertThat(gaze.look(bench.player, 16D)).isNull();
    assertThat(gaze.lookThrough(bench.player, 16D, (LivingRef creature) -> false)).isNull();
    GazeTimer.Gaze through = gaze.lookThrough(bench.player, 16D, (LivingRef creature) -> creature == zombie);
    assertThat(through).isNotNull();
    assertThat(through.target()).isSameAs(zombie);
    assertThat(gaze.lookThrough(bench.player, 16D, (LivingRef creature) -> true)).isSameAs(through);
  }

  @Test
  void aGazeThroughAWallNeverLandsOnAPlayer() {
    PlayerRef other = bench.platform.player("Other", 0.5D, SignatureBench.Y, 6.5D);
    wall();

    assertThat(new GazeTimer().lookThrough(bench.player, 16D, (LivingRef creature) -> true)).isNull();
    assertThat(other.isValid()).isTrue();
  }

  @Test
  void aSeeThroughRuleRegistersAndCancels() {
    Subscription rule = StudiedTarget.seeThrough((PlayerRef player, LivingRef creature) -> true);

    rule.cancel();
    rule.cancel();
  }

  @Test
  void aPayerThatCancelsTheHitBlocksItAllButNeverVoidDamage() {
    learnResist();
    ResistCost cost = new ResistCost("test-full-block", new ResistCost.Payer() {
      @Override
      public boolean covers(PlayerRef player, int levels) {
        return true;
      }

      @Override
      public boolean pay(PlayerRef player, int levels) {
        return true;
      }

      @Override
      public boolean cancelsHit(PlayerRef player, int level) {
        return level > 0;
      }
    });
    cost.register();
    DiscoveryMob zombie = DiscoveryMob.zombie(bench, 1D, 1D);
    bench.player.setLevel(50);
    bench.player.setHealth(20D);

    EntityDamageEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
    resist().clearCooldown(bench.player.uuid());
    EntityDamageEvent fall = bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.VOID, Id.minecraft("out_of_world"),
        10D, FinalDamage.IDENTITY));
    cost.unregister();

    assertThat(hit.isCancelled()).isTrue();
    assertThat(fall.isCancelled()).isFalse();
    assertThat(fall.damage()).isLessThan(10D);
    assertThat(ResistCost.consumeFullBlock(bench.player)).isFalse();
  }

  private void wall() {
    for (int y = 0; y < 3; y++) {
      bench.world.set(new BlockPos(0, (int) SignatureBench.Y + y, 3), FakeBlockState.of("stone"));
    }
  }

  private void learnResist() {
    bench.profile.getData().getSkillLine("discovery").setAdaptation(resist(), 1);
  }

  private DiscoveryXpResist resist() {
    for (Adaptation<?> adaptation : bench.registry.getSkill("discovery").getAdaptations()) {
      if (adaptation instanceof DiscoveryXpResist resist) {
        return resist;
      }
    }
    throw new AssertionError("No Experimental Resistance");
  }
}
