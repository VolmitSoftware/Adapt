package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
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

/** Axes leading Enchanting, second ability: Spellbark grows a layer of bark from experience when the bark is gone. */
class SpellbarkTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillEnchanting.class));
    bench = axes.bench;
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.player.setLevel(40);
    bench.player.setExpProgress(0F);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHitWithNoBarkGrowsOneStackAndSpendsExperience() {
    learn(1);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_SPELLBARK);

    struck(zombie, 4D);

    assertThat(AxesKit.barkStacks(bench.player)).isEqualTo(1);
    assertThat(bench.player.absorption()).isGreaterThan(0D);
    assertThat(bench.player.level()).isEqualTo(39);
    assertThat(cues).hasSize(1);
  }

  @Test
  void itGrowsOnlyWhenTheBarkIsEmpty() {
    learn(3);
    struck(zombie, 4D);
    bench.advance(60);
    int level = bench.player.level();

    struck(zombie, 4D);

    assertThat(AxesKit.barkStacks(bench.player)).isEqualTo(1);
    assertThat(bench.player.level()).isEqualTo(level);
  }

  @Test
  void aSecondLayerWaitsForTheInterval() {
    Spellbark bark = learn(1);
    struck(zombie, 4D);
    AxesKit.spendBark(bench.player, 1);

    struck(zombie, 4D);

    assertThat(AxesKit.barkStacks(bench.player)).isZero();
    assertThat(bench.ready(bark)).isFalse();
    assertThat(bench.player.level()).isEqualTo(39);
    assertThat(bark.cooldownMillis(1)).isEqualTo(3_000L);
    assertThat(bark.cooldownMillis(2)).isEqualTo(2_500L);
    assertThat(bark.cooldownMillis(3)).isEqualTo(2_000L);
  }

  @Test
  void nothingIsSpentBelowTheReserve() {
    learn(3);
    bench.player.setLevel(30);

    struck(zombie, 4D);

    assertThat(AxesKit.barkStacks(bench.player)).isZero();
    assertThat(bench.player.level()).isEqualTo(30);
  }

  @Test
  void theStackCapHoldsBeforeAnythingIsSpent() {
    Spellbark bark = learn(1);
    bark.getConfig().capByLevel = new int[]{0, 0, 0};

    struck(zombie, 4D);

    assertThat(AxesKit.barkStacks(bench.player)).isZero();
    assertThat(bench.player.level()).isEqualTo(40);
  }

  @Test
  void theBarkGoesOnLogout() {
    learn(1);
    struck(zombie, 4D);

    bench.adapt.post(new PlayerQuitEvent(bench.player));

    assertThat(AxesKit.barkStacks(bench.player)).isZero();
    assertThat(bench.player.absorption()).isZero();
  }

  @Test
  void theBarkGoesOnDeath() {
    learn(1);
    struck(zombie, 4D);

    bench.adapt.post(new PlayerDeathEvent(bench.player, null, null, null, DamageCause.ENTITY_ATTACK, new ArrayList<>(), 0,
        false, false, 0, 0, 0));

    assertThat(AxesKit.barkStacks(bench.player)).isZero();
    assertThat(bench.player.absorption()).isZero();
  }

  @Test
  void itNeverCancelsALethalHit() {
    learn(3);

    EntityDamageByEntityEvent hit = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, zombie, zombie,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 100D, false, FinalDamage.IDENTITY));
    bench.player.setHealth(0D);
    bench.advance(2);

    assertThat(hit.isCancelled()).isFalse();
    assertThat(hit.damage()).isEqualTo(100D);
    assertThat(AxesKit.barkStacks(bench.player)).isZero();
  }

  @Test
  void armorStandsAndBareHandsDoNotTriggerIt() {
    learn(3);
    FakeLiving stand = new FakeLiving(Id.minecraft("armor_stand"), new Loc(bench.world, 1.5D, SignatureBench.Y, 1.5D));
    stand.trait(EntityTrait.ARMOR_STAND);
    bench.world.add(stand);

    struck(stand, 4D);
    bench.player.holding(FakeItem.empty());
    struck(zombie, 4D);

    assertThat(AxesKit.barkStacks(bench.player)).isZero();
    assertThat(bench.player.level()).isEqualTo(40);
  }

  private Spellbark learn(int level) {
    axes.learn("axes", AxeBarkHide.ID, AxeBarkHide.class, 3);
    bench.ability("axes", "enchanting", AbilitySlot.SECOND, level);
    return bench.handler("axes", "enchanting", AbilitySlot.SECOND, Spellbark.class);
  }

  private void struck(EntityRef by, double damage) {
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, by, by, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), damage, false, FinalDamage.IDENTITY));
    bench.advance(2);
  }
}
