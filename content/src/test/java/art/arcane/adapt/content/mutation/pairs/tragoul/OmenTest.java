package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.tragoul.TragoulDeathSense;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Discovery, first ability: Omen outlines every hostile and neutral mob by hits left to kill. */
class OmenTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<Mutations> parents;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillDiscovery.class));
    parents = LanceTestKit.parents(Map.of(TragoulDeathSense.ID, 1));
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 7D);
  }

  @AfterEach
  void stop() {
    parents.close();
    bench.close();
  }

  private Omen omen(int level) {
    bench.ability("tragoul", "discovery", AbilitySlot.FIRST, level);
    Omen omen = bench.handler("tragoul", "discovery", AbilitySlot.FIRST, Omen.class);
    assertThat(omen).isNotNull();
    return omen;
  }

  private FakeLiving zombie(double z, double health) {
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
    zombie.setHealth(health);
    return zombie;
  }

  @Test
  void aMobThatDiesToOneHitIsRedTwoOrThreeIsGoldMoreIsWhite() {
    Omen omen = omen(1);

    assertThat(omen.colour(bench.player, zombie(4.5D, 6D))).isEqualTo(GlowColor.RED);
    assertThat(omen.colour(bench.player, zombie(4.5D, 7.5D))).isEqualTo(GlowColor.GOLD);
    assertThat(omen.colour(bench.player, zombie(4.5D, 20D))).isEqualTo(GlowColor.GOLD);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 2D);
    assertThat(omen.colour(bench.player, zombie(4.5D, 20D))).isEqualTo(GlowColor.WHITE);
  }

  @Test
  void aUnhurtMobIsShownNotOnlyAWoundedOne() {
    Omen omen = omen(1);
    FakeLiving fresh = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 6.5D);

    assertThat(omen.colour(bench.player, fresh)).isNotNull();
  }

  @Test
  void theRangeGrowsWithTheLevel() {
    FakeLiving at20 = zombie(20.5D, 20D);
    FakeLiving at30 = zombie(30.5D, 20D);
    Omen omen = omen(1);
    assertThat(omen.colour(bench.player, at20)).isNull();

    bench.kit.learn("tragoul", "discovery", AbilitySlot.FIRST, 2);
    assertThat(omen.colour(bench.player, at20)).isNotNull();
    assertThat(omen.colour(bench.player, at30)).isNull();

    bench.kit.learn("tragoul", "discovery", AbilitySlot.FIRST, 3);
    assertThat(omen.colour(bench.player, at30)).isNotNull();
  }

  @Test
  void playersAreNeverShownNotEvenWoundedOnes() {
    Omen omen = omen(3);
    FakePlayer other = new FakePlayer("Other", new Loc(bench.world, 0.5D, SignatureBench.Y, 3.5D));
    bench.world.add(other);
    other.setHealth(2D);

    assertThat(omen.colour(bench.player, other)).isNull();
  }

  @Test
  void neutralMobsOnTheListAreShownAndOtherCalmMobsAreNot() {
    Omen omen = omen(1);
    FakeLiving wolf = bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(bench.world, 0.5D, SignatureBench.Y, 4.5D)));
    FakeLiving cow = bench.world.add(new FakeLiving(Id.minecraft("cow"), new Loc(bench.world, 0.5D, SignatureBench.Y, 4.5D)));

    assertThat(omen.colour(bench.player, wolf)).isNotNull();
    assertThat(omen.colour(bench.player, cow)).isNull();
  }

  @Test
  void aDeadOrClaimedMobIsNotShown() {
    Omen omen = omen(1);
    FakeLiving dead = zombie(4.5D, 20D);
    dead.setHealth(0D);
    FakeLiving pet = zombie(4.5D, 20D);
    pet.trait(EntityTrait.VILLAGER);

    assertThat(omen.colour(bench.player, dead)).isNull();
    assertThat(omen.colour(bench.player, pet)).isNull();
  }

  @Test
  void withoutTheMutationNothingIsShown() {
    bench.kit.mutate("tragoul", "discovery");

    Omen omen = bench.handler("tragoul", "discovery", AbilitySlot.FIRST, Omen.class);

    assertThat(omen == null || omen.colour(bench.player, zombie(4.5D, 6D)) == null).isTrue();
  }
}
