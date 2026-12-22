package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Axes, third ability: Rending Mist links what your harmful brew touches and splits an axe blow across it. */
class RendingMistTest {
  private static final double HIT = 10D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillAxes.class));
    BrewTestKit.registries(bench.platform);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void learn(int level) {
    bench.ability("brewing", "axes", AbilitySlot.THIRD, level);
  }

  private FakeLiving pillager(double x, double z) {
    FakeLiving pillager = bench.world.add(new FakeLiving(Id.minecraft("pillager"), new Loc(bench.world, x, SignatureBench.Y, z)));
    pillager.trait(EntityTrait.MONSTER);
    pillager.trait(EntityTrait.ENEMY);
    return pillager;
  }

  private void splash(FakeLiving... hit) {
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "weakness"), bench.player.location(), hit);
  }

  private void swing(FakeLiving struck) {
    bench.kit.hit(bench.player, struck, HIT, false);
    bench.advance(2);
  }

  private FakeLiving[] band() {
    return new FakeLiving[]{pillager(0.5D, 2.5D), pillager(4.5D, 4.5D), pillager(-4.5D, 6.5D)};
  }

  @Test
  void anAxeSwingOnALinkedCreatureSplitsThroughTheOthers() {
    learn(1);
    FakeLiving[] band = band();
    splash(band);

    swing(band[0]);

    assertThat(band[1].damageTaken()).isCloseTo(HIT * 0.4D, within(1.0E-9D));
    assertThat(band[2].damageTaken()).isCloseTo(HIT * 0.4D, within(1.0E-9D));
    assertThat(AxeSunder.stacks(band[1])).isEqualTo(1);
  }

  @Test
  void aLevelChangeScalesTheShareAndTheLinkLength() {
    learn(3);
    FakeLiving[] band = band();
    splash(band);
    bench.advance(150);

    swing(band[0]);

    assertThat(band[1].damageTaken()).isCloseTo(HIT * 0.8D, within(1.0E-9D));
  }

  @Test
  void aLinkEndsAfterItsLength() {
    learn(1);
    FakeLiving[] band = band();
    splash(band);
    bench.advance(125);

    swing(band[0]);

    assertThat(band[1].damageTaken()).isZero();
  }

  @Test
  void aCreatureTheMistNeverTouchedIsNotInTheLink() {
    learn(1);
    FakeLiving[] band = band();
    FakeLiving bystander = pillager(2.5D, 3.5D);
    splash(band);

    swing(band[0]);

    assertThat(bystander.damageTaken()).isZero();
  }

  @Test
  void aSplashYouDidNotBrewLinksNothing() {
    learn(1);
    FakeLiving[] band = band();
    BrewTestKit.splash(bench, Potions.vanilla(Potions.Type.SPLASH, Id.minecraft("weakness")), bench.player.location(), band);

    swing(band[0]);

    assertThat(band[1].damageTaken()).isZero();
  }

  @Test
  void aHarmlessSplashLinksNothing() {
    learn(1);
    FakeLiving[] band = band();
    BrewTestKit.splash(bench, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "swiftness"), bench.player.location(), band);

    swing(band[0]);

    assertThat(band[1].damageTaken()).isZero();
  }

  @Test
  void aLingeringCloudLinksItsCreaturesToo() {
    learn(1);
    FakeLiving[] band = band();
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), bench.player.location()));
    Brews.stampCloud(cloud, bench.player.uuid());
    bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, Id.minecraft("weakness"),
        List.of(EffectInstance.of(BrewTestKit.WEAKNESS, 200, 0)), List.of(band)));

    swing(band[0]);

    assertThat(band[2].damageTaken()).isCloseTo(HIT * 0.4D, within(1.0E-9D));
  }

  @Test
  void cleaveSecondaryHitsDoNotFireTheLink() {
    learn(1);
    FakeLiving[] band = band();
    splash(band);

    AbilityDamage.deal(band[1], 5D, bench.player);
    bench.advance(2);

    assertThat(band[0].damageTaken()).isZero();
    assertThat(band[2].damageTaken()).isZero();
  }

  @Test
  void aSecondBlowInTheSameSwingFiresNothingMore() {
    learn(1);
    FakeLiving[] band = band();
    splash(band);

    bench.kit.hit(bench.player, band[0], HIT, false);
    bench.kit.hit(bench.player, band[1], HIT, false);
    bench.advance(2);

    assertThat(band[2].damageTaken()).isCloseTo(HIT * 0.4D, within(1.0E-9D));
    assertThat(band[0].damageTaken()).isZero();
  }

  @Test
  void aLinkedCreatureBehindAWallTakesNothing() {
    learn(1);
    FakeLiving[] band = band();
    splash(band);
    band[0].setLineOfSight(false);

    swing(band[0]);

    assertThat(band[1].damageTaken()).isZero();
    assertThat(band[2].damageTaken()).isZero();
  }

  @Test
  void aCreatureTwelveBlocksOffTakesNothing() {
    learn(1);
    FakeLiving struck = pillager(0.5D, 2.5D);
    FakeLiving far = pillager(0.5D, 15.5D);
    FakeLiving near = pillager(0.5D, 8.5D);
    splash(struck, far, near);

    swing(struck);

    assertThat(far.damageTaken()).isZero();
    assertThat(near.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void linkedDamageNeverChains() {
    learn(1);
    FakeLiving[] band = band();
    splash(band);

    swing(band[0]);
    bench.advance(4);

    assertThat(band[1].damageTaken()).isCloseTo(HIT * 0.4D, within(1.0E-9D));
    assertThat(band[2].damageTaken()).isCloseTo(HIT * 0.4D, within(1.0E-9D));
  }

  @Test
  void aLinkedPlayerTakesTheReducedShare() {
    learn(1);
    FakeLiving struck = pillager(0.5D, 2.5D);
    FakePlayer rival = bench.platform.player("Rival", 3.5D, SignatureBench.Y, 3.5D);
    splash(struck, rival);

    swing(struck);

    assertThat(rival.damageTaken()).isCloseTo(HIT * 0.3D, within(1.0E-9D));
  }

  @Test
  void milkEndsTheLinkOnAPlayer() {
    learn(1);
    FakeLiving struck = pillager(0.5D, 2.5D);
    FakePlayer rival = bench.platform.player("Rival", 3.5D, SignatureBench.Y, 3.5D);
    splash(struck, rival);

    bench.adapt.post(new PlayerItemConsumeEvent(rival, FakeItem.of("milk_bucket"), Hand.MAIN_HAND, null));
    swing(struck);

    assertThat(rival.damageTaken()).isZero();
  }

  @Test
  void aSwordSwingDoesNotFire() {
    learn(1);
    FakeLiving[] band = band();
    splash(band);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    swing(band[0]);

    assertThat(band[1].damageTaken()).isZero();
  }

  @Test
  void aLargeBandSplitsToNoMoreThanEightLinked() {
    learn(1);
    FakeLiving struck = pillager(0.5D, 2.5D);
    List<FakeLiving> everyone = new ArrayList<>(List.of(struck));
    for (int i = 0; i < 11; i++) {
      everyone.add(pillager(1.5D + i * 0.5D, 4.5D));
    }
    splash(everyone.toArray(new FakeLiving[0]));

    swing(struck);

    long hurt = everyone.stream().filter((FakeLiving creature) -> creature.damageTaken() > 0D).count();
    assertThat(hurt).isEqualTo(7L);
  }

  @Test
  void theBlowDrawsOneThreadCueNamingEachTarget() {
    learn(1);
    FakeLiving[] band = band();
    splash(band);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.RENDING_MIST);

    swing(band[0]);

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().integer("count", 0)).isEqualTo(2);
    assertThat(cues.getFirst().args().vector("t1", null)).isNotNull();
  }
}
