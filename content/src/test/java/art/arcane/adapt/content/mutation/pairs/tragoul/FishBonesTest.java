package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Seaborne, second ability: wet, Fish Bones spends a raw fish in place of the bone Marrow Armor uses. */
class FishBonesTest {
  private static final Id COD = Id.minecraft("cod");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Deathless armor;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillSeaborne.class));
    armor = OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    bench.player.inventory().addItem(AdaptApi.platform().host().items().create(COD, 2));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void wetTheFishIsEatenInTheBonesPlaceAndTheHitIsSoftenedOnce() {
    learn(1);
    assertThat(bench.handler("tragoul", "seaborne", AbilitySlot.SECOND, FishBones.class)).isNotNull();
    bones(4);
    bench.player.setInWater(true);

    EntityDamageByEntityEvent hit = struck(6D);
    bench.advance(1);

    assertThat(hit.damage()).isCloseTo(6D * (1D - armor.getAbsorbPercent(3)), within(1.0E-9D));
    assertThat(bench.count(COD)).isEqualTo(1);
    assertThat(bench.count(MarrowSpends.BONE)).isEqualTo(4);
  }

  @Test
  void dryTheBoneIsSpentAndNoFishIsUsed() {
    learn(3);
    bones(4);

    struck(6D);
    bench.advance(1);

    assertThat(bench.count(COD)).isEqualTo(2);
    assertThat(bench.count(MarrowSpends.BONE)).isEqualTo(3);
  }

  @Test
  void wetWithoutFishTheBoneIsSpentNormally() {
    learn(3);
    bones(4);
    bench.player.inventory().removeItem(COD, 2);
    bench.player.setInWater(true);

    struck(6D);
    bench.advance(1);

    assertThat(bench.count(MarrowSpends.BONE)).isEqualTo(3);
  }

  @Test
  void aHitMarrowDoesNotSoakUsesNoFishAndReturnsNoBone() {
    learn(3);
    bones(4);
    bench.player.setInWater(true);

    EntityDamageByEntityEvent hit = struck(1.5D);
    bench.advance(1);

    assertThat(hit.damage()).isEqualTo(1.5D);
    assertThat(bench.count(COD)).isEqualTo(2);
    assertThat(bench.count(MarrowSpends.BONE)).isEqualTo(4);
  }

  @Test
  void outOfBonesNothingHappensAndNoFishIsUsed() {
    learn(3);
    bench.player.setInWater(true);

    EntityDamageByEntityEvent hit = struck(10D);
    bench.advance(1);

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(bench.count(COD)).isEqualTo(2);
    assertThat(bench.count(MarrowSpends.BONE)).isZero();
  }

  @Test
  void theFishSoakStartsItsOwnCooldown() {
    learn(1);
    FishBones fish = bench.handler("tragoul", "seaborne", AbilitySlot.SECOND, FishBones.class);
    bones(4);
    bench.player.setInWater(true);

    struck(6D);
    bench.advance(1);

    assertThat(bench.ready(fish)).isFalse();
    assertThat(fish.cooldownMillis(1)).isEqualTo(3_000L);
    assertThat(fish.cooldownMillis(3)).isEqualTo(1_250L);
  }

  @Test
  void aCancelledHitReturnsNothing() {
    learn(3);
    bones(4);
    bench.player.setInWater(true);
    FakeLiving zombie = OverflowHealBench.zombie(bench, 1.5D, 0.5D);
    bench.adapt.bus().register(this, EntityDamageByEntityEvent.class,
        EventPriority.HIGHEST, false,
        (EntityDamageByEntityEvent e) -> e.setCancelled(true));

    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 6D, false, FinalDamage.IDENTITY));
    bench.advance(1);

    assertThat(bench.count(COD)).isEqualTo(2);
  }

  private void learn(int level) {
    bench.ability("tragoul", "seaborne", AbilitySlot.SECOND, level);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
  }

  private void bones(int amount) {
    OverflowHealBench.bones(bench, amount);
  }

  private EntityDamageByEntityEvent struck(double damage) {
    return OverflowHealBench.struck(bench, OverflowHealBench.zombie(bench, 1.5D, 0.5D), damage);
  }

  @Test
  void theScalesKnowTheFishAndTheSideTheHitCameFrom() {
    learn(1);
    bones(4);
    bench.player.setInWater(true);
    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      struck(6D);
      bench.advance(1);

      assertThat(spy.named("fish_scales")).hasSize(1);
      TragoulCueSpy.Sent sent = spy.named("fish_scales").get(0);
      assertThat(sent.entity()).isSameAs(bench.player);
      assertThat(sent.args().id("fish", null)).isEqualTo(COD);
      assertThat(sent.args().number("hx", 0D)).isCloseTo(1D, within(1.0E-9D));
    }
  }
}
