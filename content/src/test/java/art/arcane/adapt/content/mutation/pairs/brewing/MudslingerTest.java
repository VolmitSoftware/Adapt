package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Excavation, third ability: Clod Hurler's clods carry the active harmful brew and fly at more targets. */
class MudslingerTest {
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id DIRT = Id.minecraft("dirt");
  private static final int POISON_TICKS = 900;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillExcavation.class));
    BrewTestKit.registries(bench.platform);
    bench.player.holding(FakeItem.tool("iron_shovel", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  private void learn(int level) {
    bench.ability("brewing", "excavation", AbilitySlot.THIRD, level);
    ExcavationClodHurler hurler = (ExcavationClodHurler) bench.registry.getAdaptation(ExcavationClodHurler.ID);
    bench.profile.getData().getSkillLine("excavation").setAdaptation(hurler, 5);
  }

  private ItemRef poisonInOffHand() {
    ItemRef poison = BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison");
    bench.player.inventory().setOffHand(poison);
    return poison;
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    bench.platform.host().track(zombie);
    return zombie;
  }

  private List<ProjectileRef> balls() {
    List<ProjectileRef> found = new ArrayList<>();
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && SNOWBALL.equals(ball.type()) && ball.isValid()) {
        found.add(ball);
      }
    }
    return found;
  }

  /** Digs natural dirt beside the player; Clod Hurler throws at the hostiles in sight. Returns the clods in flight. */
  private List<ProjectileRef> dig() {
    BlockRef block = bench.world.set(0, SignatureBench.Y - 1, 1, "dirt").blockAt(0, SignatureBench.Y - 1, 1);
    int before = balls().size();
    bench.platform.protection().attemptBreak(bench.player, block);
    List<ProjectileRef> thrown = balls();
    return thrown.subList(before, thrown.size());
  }

  /** The clod reaches {@code target} and hits it there. */
  private void land(ProjectileRef ball, FakeLiving target) {
    ((FakeProjectile) ball).moveTo(target.location().add(0D, 1D, 0D));
    bench.adapt.post(new ProjectileHitEvent(ball, target, null, null));
  }

  private int dirtAround() {
    int total = bench.count(DIRT);
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ItemEntityRef item && item.isValid() && DIRT.equals(item.item().type())) {
        total += item.item().amount();
      }
    }
    return total;
  }

  @Test
  void aClodBurstsWithTheActiveHarmfulBrewAtLevelOne() {
    learn(1);
    poisonInOffHand();
    FakeLiving target = zombie(0.5D, 8.5D);
    FakeLiving beside = zombie(1.5D, 8.5D);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.MUDSLINGER);

    List<ProjectileRef> thrown = dig();
    assertThat(thrown).hasSize(1);
    land(thrown.getFirst(), target);
    bench.advance(2);

    EffectInstance poison = target.effect(BrewTestKit.POISON);
    assertThat(poison).isNotNull();
    assertThat(poison.durationTicks()).isLessThanOrEqualTo((int) (POISON_TICKS * 0.6D));
    assertThat(beside.effect(BrewTestKit.POISON)).isNotNull();
    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().number("radius", 0D)).isEqualTo(2D);
  }

  @Test
  void oneDigThrowsAtUpToTheLevelsTargets() {
    learn(3);
    poisonInOffHand();
    List<FakeLiving> zombies = List.of(zombie(0.5D, 8.5D), zombie(-3.5D, 9.5D), zombie(4.5D, 9.5D), zombie(0.5D, 12.5D));

    List<ProjectileRef> thrown = dig();

    assertThat(thrown).hasSize(3);
    for (int index = 0; index < thrown.size(); index++) {
      land(thrown.get(index), zombies.get(index));
    }
    bench.advance(2);
    for (int index = 0; index < thrown.size(); index++) {
      assertThat(zombies.get(index).effect(BrewTestKit.POISON)).isNotNull();
    }
  }

  @Test
  void levelOneThrowsAtOneTarget() {
    learn(1);
    poisonInOffHand();
    zombie(0.5D, 8.5D);
    zombie(-3.5D, 9.5D);
    zombie(4.5D, 9.5D);

    assertThat(dig()).hasSize(1);
  }

  @Test
  void theDugBlockDropsOncePerDig() {
    learn(3);
    poisonInOffHand();
    List<FakeLiving> zombies = List.of(zombie(0.5D, 8.5D), zombie(-3.5D, 9.5D), zombie(4.5D, 9.5D));

    List<ProjectileRef> thrown = dig();
    for (int index = 0; index < thrown.size(); index++) {
      land(thrown.get(index), zombies.get(index));
    }
    bench.advance(40);

    assertThat(thrown).hasSize(3);
    assertThat(dirtAround()).isEqualTo(1);
  }

  @Test
  void placedBlocksThrowNothing() {
    learn(3);
    poisonInOffHand();
    zombie(0.5D, 8.5D);
    BlockRef block = bench.world.set(0, SignatureBench.Y - 1, 1, "dirt").blockAt(0, SignatureBench.Y - 1, 1);
    XpProvenance.recordPlacement(block, bench.player);

    int before = balls().size();
    bench.platform.protection().attemptBreak(bench.player, block);

    assertThat(balls()).hasSize(before);
  }

  @Test
  void anEighthOfADoseIsDrawnPerClod() {
    learn(1);
    poisonInOffHand();
    FakeLiving target = zombie(0.5D, 8.5D);

    land(dig().getFirst(), target);
    bench.advance(2);
    assertThat(BrewingDoses.opened(bench.player.inventory().offHand())).isFalse();

    land(dig().getFirst(), target);
    bench.advance(2);
    assertThat(BrewingDoses.opened(bench.player.inventory().offHand())).isTrue();
  }

  @Test
  void noBurstWithoutAHarmfulActiveDose() {
    learn(3);
    bench.player.inventory().setOffHand(BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "swiftness"));
    FakeLiving target = zombie(0.5D, 8.5D);
    zombie(-3.5D, 9.5D);
    List<AdaptEffectEvent> cues = BrewTestKit.cues(bench, BrewingDeclarations.Cues.MUDSLINGER);

    List<ProjectileRef> thrown = dig();
    assertThat(thrown).hasSize(1);
    land(thrown.getFirst(), target);
    bench.advance(2);

    assertThat(target.effect(BrewTestKit.SPEED)).isNull();
    assertThat(cues).isEmpty();
  }

  @Test
  void anotherPlayersBrewCarriesNothing() {
    learn(1);
    ItemRef foreign = BrewTestKit.brewed(bench.platform.player("Other", 9.5D, SignatureBench.Y, 9.5D),
        Potions.Type.SPLASH, "poison");
    bench.player.inventory().setOffHand(foreign);
    FakeLiving target = zombie(0.5D, 8.5D);

    land(dig().getFirst(), target);
    bench.advance(2);

    assertThat(target.effect(BrewTestKit.POISON)).isNull();
  }
}
