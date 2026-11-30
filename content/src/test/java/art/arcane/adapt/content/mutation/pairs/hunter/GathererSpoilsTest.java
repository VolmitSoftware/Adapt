package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Golemancy, second ability: Gatherer Spoils hands overflow drops to a Gatherer golem. */
class GathererSpoilsTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private HunterGolems golems;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "golemancy", SkillGolemancy.class);
    golems = new HunterGolems(hunter);
  }

  @AfterEach
  void stop() {
    golems.close();
    hunter.close();
  }

  @Test
  void dropsThatDoNotFitLandAtTheGatherer() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hunter.bench.upgrade("golemancy", Forgemaster.class, 1);
    HunterMob gatherer = golems.golem(10.5D, 0.5D, GolemCoreType.GATHERER);
    fillInventory();

    kill();

    assertThat(leatherNear(gatherer)).isEqualTo(3);
  }

  @Test
  void aGathererPastTheFirstLevelReachGetsNothing() {
    hunter.learn(AbilitySlot.SECOND, 1);
    hunter.bench.upgrade("golemancy", Forgemaster.class, 1);
    HunterMob gatherer = golems.golem(20.5D, 0.5D, GolemCoreType.GATHERER);
    fillInventory();

    kill();

    assertThat(leatherNear(gatherer)).isZero();
  }

  @Test
  void aGuardianGolemTakesNothing() {
    hunter.learn(AbilitySlot.SECOND, 3);
    hunter.bench.upgrade("golemancy", Forgemaster.class, 1);
    HunterMob guardian = golems.golem(4.5D, 0.5D, GolemCoreType.GUARDIAN);
    fillInventory();

    kill();

    assertThat(leatherNear(guardian)).isZero();
  }

  private void fillInventory() {
    for (int slot = 0; slot < 41; slot++) {
      hunter.bench.player.inventory().addItem(new FakeItem(Id.minecraft("stone"), 64));
    }
  }

  private void kill() {
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    zombie.setHealth(0D);
    hunter.bench.adapt.post(new EntityDeathEvent(zombie, hunter.bench.player, hunter.bench.player, hunter.bench.player,
        DamageCause.ENTITY_ATTACK, List.<ItemRef>of(new FakeItem(Id.minecraft("leather"), 3)), 0));
  }

  private int leatherNear(HunterMob golem) {
    int count = 0;
    for (FakeItemEntity item : hunter.bench.world.items()) {
      if (item.isValid() && item.item().type().path().equals("leather")
          && item.location().distanceSquared(golem.location()) < 1D) {
        count += item.item().amount();
      }
    }
    return count;
  }
}
