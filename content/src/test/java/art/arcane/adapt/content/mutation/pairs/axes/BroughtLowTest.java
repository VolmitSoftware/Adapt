package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Hunter, third ability: Brought Low locks a fully shredded big beast's special attack. */
class BroughtLowTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeMob ravager;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillHunter.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    ravager = beast("ravager");
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void theLockLandsOnlyWhenHuntedGameReachesFullShred() {
    ability(1);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 3.5D, 61D, 2.5D);

    hit(ravager, cap() - 1);
    assertThat(handler().locked(ravager)).isFalse();
    hit(ravager, 1);
    assertThat(handler().locked(ravager)).isTrue();
    EffectInstance slow = ravager.effect(SLOWNESS);
    assertThat(slow.durationTicks()).isEqualTo(80);
    assertThat(slow.amplifier()).isZero();

    hit(zombie, cap() + 1);
    assertThat(handler().locked(zombie)).isFalse();
  }

  @Test
  void aHigherLevelLocksLongerAndSlowsHarder() {
    ability(3);

    hit(ravager, cap());

    EffectInstance slow = ravager.effect(SLOWNESS);
    assertThat(slow.durationTicks()).isEqualTo(160);
    assertThat(slow.amplifier()).isEqualTo(1);
  }

  @Test
  void theRavagersRamAndRoarPushAreBlocked() {
    ability(1);
    assertThat(push(ravager).isCancelled()).isFalse();

    hit(ravager, cap());

    assertThat(push(ravager).isCancelled()).isTrue();
  }

  @Test
  void theWardensSonicBoomIsBlocked() {
    ability(1);
    FakeMob warden = beast("warden");
    assertThat(boom(warden).isCancelled()).isFalse();

    hit(warden, cap());

    assertThat(boom(warden).isCancelled()).isTrue();
    assertThat(warden.specialDelay()).isEqualTo(80);
  }

  @Test
  void bossesGetOnlyTheSlowness() {
    ability(1);
    FakeMob wither = beast("wither");
    wither.trait(EntityTrait.BOSS);

    hit(wither, cap());

    assertThat(wither.hasEffect(SLOWNESS)).isTrue();
    assertThat(handler().locked(wither)).isFalse();
  }

  @Test
  void playersAreNeverAffected() {
    ability(1);
    FakePlayer rival = axes.bench.world.add(new FakePlayer("Rival", new Loc(axes.bench.world, 0.5D, 61D, 2.5D)));
    axes.bench.platform.host().track(rival);

    hit(rival, cap() + 1);

    assertThat(rival.hasEffect(SLOWNESS)).isFalse();
    assertThat(handler().locked(rival)).isFalse();
  }

  @Test
  void playerBuiltGolemsAreSkipped() {
    ability(1);
    FakeMob golem = beast("iron_golem");
    golem.setPlayerCreated(true);

    hit(golem, cap());

    assertThat(golem.hasEffect(SLOWNESS)).isFalse();
    assertThat(handler().locked(golem)).isFalse();
  }

  @Test
  void theSameCreatureWaitsOutItsCooldown() {
    ability(1);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_BROUGHT_LOW);
    SunderingCleave cleave = AxesKit.sunderingCleave(axes.bench.player);

    hit(ravager, cap());
    cleave.reset(ravager);
    hit(ravager, cap());
    assertThat(cues).hasSize(1);

    handler().getConfig().perMobCooldownMillisByLevel = new long[]{-1L, -1L, -1L};
    cleave.reset(ravager);
    hit(ravager, cap());
    assertThat(cues).hasSize(2);
  }

  @Test
  void withoutTheAbilityNothingIsLocked() {
    axes.bench.kit.mutate("axes", "hunter");
    axes.bench.upgrade("axes", SunderingCleave.class, 1);

    hit(ravager, cap() + 1);

    assertThat(ravager.hasEffect(SLOWNESS)).isFalse();
  }

  private FakeMob beast(String type) {
    FakeMob mob = FakeMob.at(axes.bench.world, Id.minecraft(type), 0.5D, 61D, 2.5D);
    mob.trait(EntityTrait.ENEMY);
    return mob;
  }

  private EntityKnockbackEvent push(FakeMob from) {
    EntityKnockbackEvent push = new EntityKnockbackEvent(axes.bench.player, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(0D, 0.8D, 1D));
    push.setSources(from, from);
    return axes.bench.adapt.post(push);
  }

  private EntityDamageByEntityEvent boom(FakeMob warden) {
    return axes.bench.adapt.post(new EntityDamageByEntityEvent(axes.bench.player, warden, warden, DamageCause.SONIC_BOOM,
        Id.minecraft("sonic_boom"), 10D, false, FinalDamage.IDENTITY));
  }

  private void ability(int level) {
    axes.bench.ability("axes", "hunter", AbilitySlot.THIRD, level);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
  }

  private int cap() {
    return AxesKit.sunderCap(axes.bench.player);
  }

  private void hit(FakeLiving target, int times) {
    for (int i = 0; i < times; i++) {
      axes.bench.kit.hit(axes.bench.player, target, 1D, false);
    }
  }

  private BroughtLow handler() {
    return axes.bench.handler("axes", "hunter", AbilitySlot.THIRD, BroughtLow.class);
  }
}
