package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Enchanting, second ability: Knockout Lore drops siphon experience again. */
class KnockoutLoreTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillEnchanting.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(FlyInPort.class);
    moves.close();
    bench.close();
  }

  private KnockoutLore learn(int level) {
    bench.ability("unarmed", "enchanting", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "enchanting", AbilitySlot.SECOND, KnockoutLore.class);
  }

  private void enchantedHelmet() {
    FakeItem helmet = FakeItem.of("iron_helmet");
    helmet.setEnchantment(Id.minecraft("protection"), 2);
    helmet.setEnchantment(Id.minecraft("unbreaking"), 1);
    zombie.setEquipment(EquipmentSlot.HEAD, helmet);
  }

  @Test
  void aSuckerPunchKillDropsTheSiphonAgainAndAHalfAtTheFirstLevel() {
    learn(1);
    enchantedHelmet();
    bench.player.setSprinting(true);

    moves.kill(zombie);

    assertThat(bench.world.experience().stream().mapToInt(Integer::intValue).sum()).isEqualTo(36);
  }

  @Test
  void theTopLevelDropsTwoAndAHalfTimes() {
    learn(3);
    enchantedHelmet();
    bench.player.setSprinting(true);

    moves.kill(zombie);

    assertThat(bench.world.experience().stream().mapToInt(Integer::intValue).sum()).isEqualTo(60);
  }

  @Test
  void aWalkingKillDropsNothing() {
    learn(3);
    enchantedHelmet();

    moves.kill(zombie);

    assertThat(bench.world.experience()).isEmpty();
  }

  @Test
  void theSiphonFliesToThePlayerBeforeTheExperienceLands() {
    learn(1);
    enchantedHelmet();
    bench.player.setSprinting(true);
    List<Integer> flown = new ArrayList<>();
    AdaptPorts.install(FlyInPort.class, new FlyInPort() {
      @Override
      public boolean flyExperience(int experience, Loc from, EntityRef to, FlyInSpec spec) {
        flown.add(experience);
        return true;
      }
    });

    moves.kill(zombie);

    assertThat(flown).containsExactly(36);
    assertThat(bench.world.experience()).isEmpty();
  }
}
