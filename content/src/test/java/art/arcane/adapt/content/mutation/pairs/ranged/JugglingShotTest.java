package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ranged leading Swords, third ability: Juggling Shot rewards a jumping sword crit on a creature you shot out of the
 * air.
 */
class JugglingShotTest {
  private static final Id SWORD = Id.minecraft("iron_sword");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving spider;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillSwords.class));
    archery = new Archery(bench);
    spider = bench.world.add(new FakeLiving(Id.minecraft("spider"), new Loc(bench.world, 0.5D, SignatureBench.Y + 1D, 8.5D)));
    spider.trait(EntityTrait.MONSTER);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private double crit(FakeLiving target) {
    bench.player.holding(new FakeItem(SWORD, 1));
    return bench.kit.hit(bench.player, target, 6D, true).damage();
  }

  @Test
  void aReadiedSwordLetsAnArrowLaunchAndASprintingCutFinish() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 3.5D);
    bench.player.inventory().setItem(6, FakeItem.tool("iron_sword", 250));
    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(2);
    assertThat(zombie.velocity().y()).isGreaterThan(0.8D);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.player.setSprinting(true);
    assertThat(bench.kit.hit(bench.player, zombie, 6D, false).damage()).isEqualTo(10D);
    assertThat(bench.kit.hit(bench.player, zombie, 6D, false).damage()).isEqualTo(6D);
  }

  @Test
  void aCritAfterShootingALeapingSpiderDealsExtraDamage() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 1);
    spider.setOnGround(false);
    archery.hit(archery.loose(), spider, 2D);
    spider.setOnGround(true);

    assertThat(crit(spider)).isEqualTo(8D);
  }

  @Test
  void aCritAfterShootingALevitatingCreatureDealsExtraDamage() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    zombie.addEffect(EffectInstance.of(Id.minecraft("levitation"), 40, 0));
    archery.hit(archery.loose(), zombie, 2D);

    assertThat(crit(zombie)).isEqualTo(10D);
  }

  @Test
  void anArrowOnAGroundedZombieMarksNothing() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    archery.hit(archery.loose(), zombie, 2D);
    bench.advance(3);

    assertThat(crit(zombie)).isEqualTo(6D);
  }

  @Test
  void anArrowOnAPhantomMarksNothing() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 3);
    FakeLiving phantom = bench.world.add(new FakeLiving(Id.minecraft("phantom"), new Loc(bench.world, 0.5D, SignatureBench.Y + 4D, 8.5D)));
    phantom.trait(EntityTrait.MONSTER);
    phantom.setOnGround(false);
    archery.hit(archery.loose(), phantom, 2D);

    assertThat(crit(phantom)).isEqualTo(6D);
  }

  @Test
  void theMarkIsSpentByTheFirstCrit() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 1);
    spider.setOnGround(false);
    archery.hit(archery.loose(), spider, 2D);
    crit(spider);

    assertThat(crit(spider)).isEqualTo(6D);
  }

  @Test
  void aPlainSwingGetsNothing() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 3);
    spider.setOnGround(false);
    archery.hit(archery.loose(), spider, 2D);
    bench.player.holding(new FakeItem(SWORD, 1));

    assertThat(bench.kit.hit(bench.player, spider, 6D, false).damage()).isEqualTo(6D);
  }

  @Test
  void aCritAfterTheWindowGetsNothing() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 3);
    spider.setOnGround(false);
    archery.hit(archery.loose(), spider, 2D);
    bench.advance(101);

    assertThat(crit(spider)).isEqualTo(6D);
  }

  @Test
  void aCritOnACreatureSomeoneElseShotGetsNothing() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 3);
    FakePlayer other = bench.world.add(new FakePlayer("Other", new Loc(bench.world, 4.5D, SignatureBench.Y, 0.5D)));
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Archery.ARROW, other.eyeLocation()));
    arrow.setShooter(other);
    spider.setOnGround(false);
    bench.adapt.post(new EntityDamageByEntityEvent(spider, arrow, other, DamageCause.PROJECTILE, Archery.ARROW, 2D, false,
        FinalDamage.IDENTITY));

    assertThat(crit(spider)).isEqualTo(6D);
  }

  @Test
  void aCritOnACreatureCagedByHuntersWebStillTearsItFree() {
    bench.ability("ranged", "swords", AbilitySlot.THIRD, 1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    bench.upgrade("ranged", HuntersWeb.class, 3);
    FakeProjectile arrow = archery.loose();
    HuntersWeb.WEB_LEVEL.set(arrow, 3);
    archery.hit(arrow, zombie, 2D);
    bench.advance(1);
    assertThat(webbed()).as("caged").isTrue();
    bench.advance(2);

    assertThat(crit(zombie)).isEqualTo(8D);
    assertThat(webbed()).isFalse();
  }

  private boolean webbed() {
    for (int y = SignatureBench.Y; y <= SignatureBench.Y + 2; y++) {
      if (bench.world.blockAt(0, y, 8).type().equals(Id.minecraft("cobweb"))) {
        return true;
      }
    }
    return bench.world.blockAt(1, SignatureBench.Y + 1, 8).type().equals(Id.minecraft("cobweb"))
        || bench.world.blockAt(0, SignatureBench.Y + 1, 9).type().equals(Id.minecraft("cobweb"));
  }
}
