package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Hunter, second ability: Snare Bait bursts a stored cloud around the monster that trips a snare. */
class SnareBaitTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillHunter.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aBaitedSnareDosesTheMonsterThatWalksIn() {
    bench.ability("brewing", "hunter", AbilitySlot.SECOND, 1);
    SnareBait ability = bench.handler("brewing", "hunter", AbilitySlot.SECOND, SnareBait.class);
    Loc snare = setSnare();
    bait(snare);
    FakeLiving zombie = MutationKit.zombie(bench.world, snare.x(), snare.y(), snare.z());

    ability.onTick();
    bench.advance(1);

    assertThat(zombie.effect(BrewTestKit.POISON)).isEqualTo(EffectInstance.of(BrewTestKit.POISON, 225, 0));
  }

  @Test
  void theBaitIsUsedOnce() {
    bench.ability("brewing", "hunter", AbilitySlot.SECOND, 3);
    SnareBait ability = bench.handler("brewing", "hunter", AbilitySlot.SECOND, SnareBait.class);
    Loc snare = setSnare();
    bait(snare);
    MutationKit.zombie(bench.world, snare.x(), snare.y(), snare.z());
    ability.onTick();
    bench.advance(1);
    FakeLiving second = MutationKit.zombie(bench.world, snare.x(), snare.y(), snare.z());

    ability.onTick();
    bench.advance(1);

    assertThat(second.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void anUnbaitedSnareSpringsNoCloud() {
    bench.ability("brewing", "hunter", AbilitySlot.SECOND, 3);
    SnareBait ability = bench.handler("brewing", "hunter", AbilitySlot.SECOND, SnareBait.class);
    Loc snare = setSnare();
    FakeLiving zombie = MutationKit.zombie(bench.world, snare.x(), snare.y(), snare.z());

    ability.onTick();
    bench.advance(1);

    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
  }

  @Test
  void theBurstLeavesAPlayerWhereFightingIsOffUnharmed() {
    bench.ability("brewing", "hunter", AbilitySlot.SECOND, 3);
    SnareBait ability = bench.handler("brewing", "hunter", AbilitySlot.SECOND, SnareBait.class);
    Loc snare = setSnare();
    bait(snare);
    FakeLiving zombie = MutationKit.zombie(bench.world, snare.x(), snare.y(), snare.z());
    FakePlayer bystander = bench.platform.player("Bystander", snare.x() + 1D, snare.y(), snare.z());

    BrewTestKit.withoutPvp(() -> {
      ability.onTick();
      bench.advance(1);
    });

    assertThat(bystander.effect(BrewTestKit.POISON)).isNull();
    assertThat(zombie.effect(BrewTestKit.POISON)).isNotNull();
  }

  @Test
  void aSnareClickThatSetsNoSnareTakesNoBait() {
    bench.ability("brewing", "hunter", AbilitySlot.SECOND, 3);
    SnareBait ability = bench.handler("brewing", "hunter", AbilitySlot.SECOND, SnareBait.class);
    BlockRef ground = bench.world.set(5, SignatureBench.Y - 1, 5, "grass_block").blockAt(5, SignatureBench.Y - 1, 5);
    ItemRef item = HunterSnares.buildSnareItem(1);
    bench.player.holding(item);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, item,
        ground, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
    Loc snare = ground.relative(BlockFace.UP).center();
    FakeEntity cloud = bait(snare);
    FakeLiving zombie = MutationKit.zombie(bench.world, snare.x(), snare.y(), snare.z());

    ability.onTick();
    bench.advance(1);

    assertThat(cloud.isValid()).isTrue();
    assertThat(zombie.effect(BrewTestKit.POISON)).isNull();
  }

  private Loc setSnare() {
    bench.upgrade("hunter", StalkersTrail.class, 1);
    bench.player.setSneaking(true);
    BlockRef ground = bench.world.set(5, SignatureBench.Y - 1, 5, "grass_block").blockAt(5, SignatureBench.Y - 1, 5);
    ItemRef snare = HunterSnares.buildSnareItem(1);
    bench.player.holding(snare);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, snare,
        ground, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));
    assertThat(bench.player.inventory().mainHand().isEmpty()).as("snare set").isTrue();
    return ground.relative(BlockFace.UP).center();
  }

  private FakeEntity bait(Loc snare) {
    ItemRef potion = BrewTestKit.brewed(bench.player, Potions.Type.LINGERING, "poison");
    FakeProjectile thrown = new FakeProjectile(potion.type(), snare);
    thrown.setShooter(bench.player);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), snare));
    bench.adapt.post(new LingeringPotionSplashEvent(thrown, potion, cloud));
    return cloud;
  }
}
