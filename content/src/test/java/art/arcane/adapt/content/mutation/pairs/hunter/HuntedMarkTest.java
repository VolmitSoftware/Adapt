package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.ChronosDeclarations;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Chronos, second ability: Hunted Mark sets a rewind mark from just before a heavy hit. */
class HuntedMarkTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "chronos", SkillChronos.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("chronos", SecondChance.class, 1);
    hunter.bench.player.setHealth(12D);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHeavyHitMarksTheSpotTheRewindReturnsTo() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    hunter.tick(AbilitySlot.SECOND);
    moveAway();
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 4D);

    swap();

    assertThat(hunter.bench.player.location().x()).isEqualTo(0.5D);
  }

  @Test
  void aLightHitSetsNoMark() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    hunter.tick(AbilitySlot.SECOND);
    moveAway();

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 1D);
    swap();

    assertThat(hunter.bench.player.location().x()).isEqualTo(10.5D);
  }

  @Test
  void theMarkIsSpentOnce() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    hunter.tick(AbilitySlot.SECOND);
    moveAway();
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 4D);
    swap();
    moveAway();

    swap();

    assertThat(hunter.bench.player.location().x()).isEqualTo(10.5D);
  }

  @Test
  void onItsOwnKeyTheChronosTriggerTakesTheMarkWithoutSneaking() {
    hunter.close();
    FakeBindings keys = FakeBindings.install();
    keys.rebind(ChronosDeclarations.TRIGGER);
    start();
    hunter.relearn(AbilitySlot.SECOND, 1);
    hunter.tick(AbilitySlot.SECOND);
    moveAway();
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 4D);
    swap();
    assertThat(hunter.bench.player.location().x()).isEqualTo(10.5D);

    hunter.bench.player.setSneaking(false);
    keys.press(hunter.bench.player, ChronosDeclarations.TRIGGER);
    hunter.bench.advance(2);

    assertThat(hunter.bench.player.location().x()).isEqualTo(0.5D);
  }

  private void moveAway() {
    hunter.bench.player.moveTo(new Loc(hunter.bench.world, 10.5D, SignatureBench.Y, 0.5D));
  }

  private PlayerSwapHandItemsEvent swap() {
    hunter.bench.player.setSneaking(true);
    return hunter.bench.adapt.post(new PlayerSwapHandItemsEvent(hunter.bench.player, FakeItem.empty(), FakeItem.empty()));
  }
}
