package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.content.adaptation.stealth.StealthSnatch;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Nether, second ability: Lava Snatch snatches drops out of lava and fire as they start to burn. */
class LavaSnatchTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDropHurtByLavaIsPulledWhileYouSneak() {
    learn(1, bench.profile);
    assertThat(bench.handler("stealth", "nether", AbilitySlot.SECOND, LavaSnatch.class)).isNotNull();
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 3.5D);
    drop.setFireTicks(40);
    bench.player.setSneaking(true);

    EntityDamageEvent burn = burn(drop, DamageCause.LAVA);

    assertThat(burn.isCancelled()).isTrue();
    assertThat(bench.player.inventory().contains(Id.minecraft("diamond"), 1)).isTrue();
    assertThat(drop.isValid()).isFalse();
  }

  @Test
  void fireCountsLikeLava() {
    learn(1, bench.profile);
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 1.5D);
    bench.player.setSneaking(true);

    burn(drop, DamageCause.FIRE_TICK);

    assertThat(bench.player.inventory().contains(Id.minecraft("diamond"), 1)).isTrue();
  }

  @Test
  void aDropIsSnatchedWithoutYouMoving() {
    learn(1, bench.profile);
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 1.5D);
    bench.player.setSneaking(true);

    burn(drop, DamageCause.LAVA);

    assertThat(bench.player.inventory().contains(Id.minecraft("diamond"), 1)).isTrue();
  }

  @Test
  void withAutomaticControlNoSneakIsNeeded() {
    learn(1, bench.profile);
    StealthSnatch snatch = (StealthSnatch) bench.registry.getAdaptation(StealthSnatch.ID);
    assertThat(PlayerPreferences.set(snatch, bench.profile, StealthSnatch.CONTROL, StealthSnatch.Control.AUTOMATIC)).isTrue();
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 1.5D);

    burn(drop, DamageCause.LAVA);

    assertThat(bench.player.inventory().contains(Id.minecraft("diamond"), 1)).isTrue();
  }

  @Test
  void standingWithSneakControlNothingIsPulled() {
    learn(1, bench.profile);
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 1.5D);

    EntityDamageEvent burn = burn(drop, DamageCause.LAVA);

    assertThat(burn.isCancelled()).isFalse();
    assertThat(bench.player.inventory().contains(Id.minecraft("diamond"), 1)).isFalse();
  }

  @Test
  void withItemSnatchSwitchedOffNothingIsPulled() {
    learn(1, bench.profile);
    assertThat(PlayerPreferences.set(bench.registry.getAdaptation(StealthSnatch.ID), bench.profile, CommonPreferences.ENABLED,
        CommonPreferences.Toggle.OFF)).isTrue();
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 1.5D);
    bench.player.setSneaking(true);

    burn(drop, DamageCause.LAVA);

    assertThat(bench.player.inventory().contains(Id.minecraft("diamond"), 1)).isFalse();
  }

  @Test
  void aDropYouThrewIntoLavaIsLeftToBurn() {
    learn(1, bench.profile);
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 1.5D);
    drop.setThrower(bench.player.uuid());
    bench.player.setSneaking(true);

    EntityDamageEvent burn = burn(drop, DamageCause.LAVA);

    assertThat(burn.isCancelled()).isFalse();
    assertThat(drop.isValid()).isTrue();
  }

  @Test
  void aDropAnotherPlayerThrewIsLeftToBurn() {
    learn(1, bench.profile);
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 1.5D);
    drop.setThrower(UUID.randomUUID());
    bench.player.setSneaking(true);

    burn(drop, DamageCause.LAVA);

    assertThat(drop.isValid()).isTrue();
  }

  @Test
  void aDropOutsideTheReachBurns() {
    learn(1, bench.profile);
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 7D);
    bench.player.setSneaking(true);

    burn(drop, DamageCause.LAVA);

    assertThat(drop.isValid()).isTrue();
  }

  @Test
  void theNearestOfTwoPlayersGetsIt() {
    learn(1, bench.profile);
    bench.player.setSneaking(true);
    FakePlayer rival = bench.platform.player("Rival", 3.5D, SignatureBench.Y, 0.5D);
    learn(1, bench.adapt.join(rival));
    rival.setSneaking(true);
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 2.5D);

    burn(drop, DamageCause.LAVA);

    assertThat(rival.inventory().contains(Id.minecraft("diamond"), 1)).isTrue();
    assertThat(bench.player.inventory().contains(Id.minecraft("diamond"), 1)).isFalse();
  }

  @Test
  void aNearerPlayerWithoutLavaSnatchDoesNotBlockYou() {
    learn(1, bench.profile);
    bench.player.setSneaking(true);
    FakePlayer rival = bench.platform.player("Rival", 3.5D, SignatureBench.Y, 0.5D);
    bench.adapt.join(rival);
    rival.setSneaking(true);
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 2.5D);

    burn(drop, DamageCause.LAVA);

    assertThat(bench.player.inventory().contains(Id.minecraft("diamond"), 1)).isTrue();
  }

  @Test
  void withAFullInventoryTheDropLandsAtYourFeet() {
    learn(1, bench.profile);
    for (int slot = 0; slot < bench.player.inventory().size(); slot++) {
      bench.player.inventory().setItem(slot, bench.platform.host().items().create(Id.minecraft("cobblestone")).copyWithAmount(64));
    }
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 2.5D);
    drop.setFireTicks(40);
    bench.player.setSneaking(true);

    EntityDamageEvent burn = burn(drop, DamageCause.LAVA);

    assertThat(burn.isCancelled()).isTrue();
    assertThat(drop.isValid()).isTrue();
    assertThat(drop.fireTicks()).isZero();
    assertThat(drop.location().distance(bench.player.location())).isLessThan(0.01D);
  }

  @Test
  void aDropHurtByAnythingElseIsIgnored() {
    learn(3, bench.profile);
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 1.5D);
    bench.player.setSneaking(true);

    EntityDamageEvent blast = burn(drop, DamageCause.ENTITY_EXPLOSION);

    assertThat(blast.isCancelled()).isFalse();
    assertThat(bench.player.inventory().contains(Id.minecraft("diamond"), 1)).isFalse();
  }

  /** Learns Lava Snatch at {@code level} and Item Snatch at level 1 for {@code profile}. */
  private void learn(int level, AdaptPlayer profile) {
    MutationKit kit = profile == bench.profile ? bench.kit : new MutationKit(bench.adapt, profile);
    kit.mutate("stealth", "nether");
    kit.learn("stealth", "nether", AbilitySlot.SECOND, level);
    profile.getData().getSkillLine("stealth").setAdaptation(bench.registry.getAdaptation(StealthSnatch.ID), 1);
  }

  private EntityDamageEvent burn(FakeItemEntity drop, DamageCause cause) {
    return bench.adapt.post(new EntityDamageEvent(drop, cause, Id.minecraft(cause == DamageCause.LAVA ? "lava" : "on_fire"),
        1D, FinalDamage.IDENTITY));
  }

  @Test
  void aSavedDropHissesWhereItBurnedNotAtYourFeet() {
    learn(1, bench.profile);
    FakeItemEntity drop = PairTests.drop(bench, "diamond", 1, 3.5D);
    bench.player.setSneaking(true);
    List<AdaptEffectEvent> hisses = StealthCueLog.cues(bench, "lava_snatch");

    burn(drop, DamageCause.LAVA);

    assertThat(hisses).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.type()).isEqualTo(AdaptEffectEvent.Type.CUE);
      assertThat(event.location().x()).isEqualTo(4D);
    });
  }
}
