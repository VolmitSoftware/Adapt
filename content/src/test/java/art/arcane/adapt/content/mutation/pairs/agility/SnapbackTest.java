package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Chronos, second ability: Snapback returns to the dash start and echoes the hits landed since. */
class SnapbackTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void swapHandsInsideTheWindowReturnsAndEchoesAtHalfAtLevelOne() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 6.5D, 0.5D);
    dashTo(5.5D);
    melee(zombie, 6D);

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isTrue();
    assertThat(bench.player.location().x()).isCloseTo(0.5D, within(1.0E-6D));
    assertThat(bench.player.fallDistance()).isZero();
    assertThat(zombie.health()).isCloseTo(17D, within(1.0E-6D));
    assertThat(bench.ready(handler())).isFalse();
  }

  @Test
  void aHigherLevelEchoesTheFullHit() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 6.5D, 0.5D);
    dashTo(5.5D);
    melee(zombie, 6D);
    melee(zombie, 4D);

    swap();

    assertThat(zombie.health()).isCloseTo(10D, within(1.0E-6D));
  }

  @Test
  void sneakAndSwapHandsIsLeftToSecondChance() {
    learn(3);
    dashTo(5.5D);
    bench.player.setSneaking(true);

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isFalse();
    assertThat(bench.player.location().x()).isCloseTo(5.5D, within(1.0E-6D));
  }

  @Test
  void aMissedSwingNeverReturns() {
    learn(3);
    dashTo(5.5D);

    AgilityParents.leftClickAir(bench);
    bench.advance(2);

    assertThat(bench.player.location().x()).isCloseTo(5.5D, within(1.0E-6D));
    assertThat(bench.ready(handler())).isTrue();
  }

  @Test
  void aSwapAfterTheWindowSwapsHandsAsNormal() {
    learn(1);
    dashTo(5.5D);
    bench.advance(61);

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isFalse();
    assertThat(bench.player.location().x()).isCloseTo(5.5D, within(1.0E-6D));
  }

  @Test
  void theEchoIsCappedPerCreatureAndLowerOnPlayers() {
    learn(3);
    AgilityMob brute = AgilityMob.at(bench, "zombie", 6.5D, 0.5D);
    brute.setHealth(20D);
    FakePlayer rival = bench.platform.player("Rival", 6.5D, SignatureBench.Y, 1.5D);
    bench.adapt.join(rival);
    rival.setHealth(20D);
    dashTo(5.5D);
    melee(brute, 30D);
    melee(rival, 16D);

    swap();

    assertThat(brute.health()).isCloseTo(0D, within(1.0E-6D));
    assertThat(rival.health()).isCloseTo(14D, within(1.0E-6D));
  }

  @Test
  void aRefusedReturnKeepsTheCooldownFree() {
    learn(3);
    dashTo(5.5D);
    bench.world.set(0, SignatureBench.Y, 0, "stone");
    bench.world.set(0, SignatureBench.Y + 1, 0, "stone");

    PlayerSwapHandItemsEvent swap = swap();

    assertThat(swap.isCancelled()).isFalse();
    assertThat(bench.player.location().x()).isCloseTo(5.5D, within(1.0E-6D));
    assertThat(bench.ready(handler())).isTrue();
  }

  /** Air dashes from the bench spot and lands in the air at {@code x}. */
  private void dashTo(double x) {
    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);
    bench.advance(1);
    bench.player.setSprinting(false);
    bench.player.setFallDistance(3F);
    bench.player.teleport(new Loc(bench.world, x, SignatureBench.Y + 1D, 0.5D), TeleportCause.PLUGIN);
  }

  private void melee(FakeLiving target, double damage) {
    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(target, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
    assertThat(hit.isCancelled()).isFalse();
  }

  private PlayerSwapHandItemsEvent swap() {
    PlayerSwapHandItemsEvent swap = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, FakeItem.empty(),
        FakeItem.empty()));
    bench.advance(1);
    return swap;
  }

  private Snapback handler() {
    return bench.handler("agility", "chronos", AbilitySlot.SECOND, Snapback.class);
  }

  private void learn(int level) {
    bench.ability("agility", "chronos", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
