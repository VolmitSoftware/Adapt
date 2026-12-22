package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Blocking, second ability: Blindside Bash staggers what a bash catches unaware. */
class BlindsideBashTest {
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SHIELD = Id.minecraft("shield");

  @TempDir
  Path data;

  private SignatureBench bench;
  private BlindsideBash blindside;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillBlocking.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("stealth", "blocking", AbilitySlot.SECOND, level);
    blindside = bench.handler("stealth", "blocking", AbilitySlot.SECOND, BlindsideBash.class);
    assertThat(blindside).isNotNull();
    for (Adaptation<?> adaptation : new ArrayList<>(bench.registry.getSkill("blocking").getAdaptations())) {
      if (adaptation instanceof BlockingBulwarkBash found) {
        bench.profile.getData().getSkillLine("blocking").setAdaptation(found, 5);
      }
    }
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setSneaking(true);
    bench.player.setSprinting(true);
    bench.player.setOnGround(false);
    bench.player.setFallDistance(1F);
    PairTests.unseen(bench);
  }

  private FakeMob mob(String type, double x, double z) {
    FakeMob mob = new FakeMob(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, z));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    bench.world.add(mob);
    bench.platform.host().track(mob);
    return mob;
  }

  /** A sprinting, falling shield strike on {@code target}, through every priority as the platform posts it. */
  private EntityDamageByEntityEvent bash(LivingRef target) {
    return BridgedPost.post(bench.adapt.bus(), () -> new EntityDamageByEntityEvent(target, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 4D, true, FinalDamage.IDENTITY));
  }

  private void pass(int ticks) {
    clock.advance(ticks * 50L);
    bench.advance(ticks);
  }

  @Test
  void anUnawareRavagerIsStaggeredForTwoSecondsAtLevelOne() {
    learn(1);
    FakeMob ravager = mob("ravager", 2.5D, 0.5D);

    bash(ravager);

    assertThat(Roots.dazed(ravager)).isTrue();
    pass(39);
    assertThat(Roots.dazed(ravager)).isTrue();
    pass(2);
    assertThat(Roots.dazed(ravager)).isFalse();
  }

  @Test
  void theStaggerLastsThreeSecondsAtLevelTwoAndThree() {
    learn(2);
    FakeMob ravager = mob("ravager", 2.5D, 0.5D);

    bash(ravager);

    pass(41);
    assertThat(Roots.dazed(ravager)).isTrue();
    pass(20);
    assertThat(Roots.dazed(ravager)).isFalse();
  }

  @Test
  void theSameCreatureCannotBeStaggeredAgainForFifteenSecondsAfterItEnds() {
    learn(1);
    FakeMob ravager = mob("ravager", 2.5D, 0.5D);
    bash(ravager);
    pass(41);

    assertThat(blindside.unaware(bench.player, ravager)).as("just ended").isFalse();
    clock.advance(14_000L);
    assertThat(blindside.unaware(bench.player, ravager)).as("still immune").isFalse();
    clock.advance(1_100L);
    assertThat(blindside.unaware(bench.player, ravager)).as("immunity over").isTrue();
  }

  @Test
  void theBashDoesNotRevealThePlayerOrTurnTheCreature() {
    learn(1);
    PairTests.meld(bench);
    bench.player.setOnGround(false);
    bench.player.setFallDistance(1F);
    FakeMob ravager = mob("ravager", 2.5D, 0.5D);

    bash(ravager);
    bench.advance(2);

    assertThat(PairTests.veiled(bench)).isTrue();
    assertThat(ravager.target()).isNull();
  }

  @Test
  void theSplashBlindsShovesAndDropsTheTargetOfMobsWithinThreeBlocks() {
    learn(1);
    FakeMob ravager = mob("ravager", 2.5D, 0.5D);
    FakeMob near = mob("pillager", 2.5D, 2.5D);
    near.setTarget(bench.player);
    FakeMob far = mob("pillager", 2.5D, 5.5D);
    far.setTarget(bench.player);

    bash(ravager);
    bench.advance(1);

    EffectInstance blind = near.effect(BLINDNESS);
    assertThat(blind).isNotNull();
    assertThat(blind.durationTicks()).isEqualTo(40);
    assertThat(near.velocity().z()).isPositive();
    assertThat(near.target()).isNull();
    assertThat(far.effect(BLINDNESS)).isNull();
    assertThat(far.target()).isNotNull();
  }

  @Test
  void aPlayerIsSlowedForASecondAndLosesTheShieldForThreeInsteadOfBeingStaggered() {
    learn(1);
    FakePlayer foe = bench.platform.player("Foe", 2.5D, SignatureBench.Y, 0.5D);
    foe.addEffect(EffectInstance.of(Id.minecraft("invisibility"), 600, 0));
    BashLanded.post(bench.player, foe, BashLanded.Source.TEMPERED_AEGIS);

    EffectInstance slow = foe.effect(SLOWNESS);
    assertThat(slow).isNotNull();
    assertThat(slow.durationTicks()).isEqualTo(20);
    assertThat(slow.amplifier()).isEqualTo(1);
    assertThat(foe.hasCooldown(SHIELD)).isTrue();
    assertThat(Roots.dazed(foe)).isFalse();
  }

  @Test
  void aCreatureThatCanSeeYouTakesANormalBash() {
    learn(1);
    bench.player.removeEffect(Id.minecraft("invisibility"));
    FakeMob ravager = mob("ravager", 2.5D, 0.5D);
    ravager.setTarget(bench.player);

    bash(ravager);

    assertThat(Roots.dazed(ravager)).isFalse();
    assertThat(ravager.effect(BLINDNESS)).isNull();
  }

  @Test
  void aTemperedAegisSlamStaggersAnUnawareCreatureToo() {
    learn(1);
    FakeMob ravager = mob("ravager", 2.5D, 0.5D);

    BashLanded.post(bench.player, ravager, BashLanded.Source.TEMPERED_AEGIS);

    assertThat(Roots.dazed(ravager)).isTrue();
  }

  @Test
  void aBossIsNeverStaggered() {
    learn(1);
    FakeMob warden = mob("warden", 2.5D, 0.5D);
    List<AdaptEffectEvent> cues = StealthCueLog.cues(bench, "blindside_bash");

    BashLanded.post(bench.player, warden, BashLanded.Source.TEMPERED_AEGIS);

    assertThat(Roots.dazed(warden)).isFalse();
    assertThat(cues).isEmpty();
  }

  @Test
  void theStaggerShowsItsCueWithTheBlindRadius() {
    learn(1);
    List<AdaptEffectEvent> cues = StealthCueLog.cues(bench, "blindside_bash");

    BashLanded.post(bench.player, mob("ravager", 2.5D, 0.5D), BashLanded.Source.TEMPERED_AEGIS);

    assertThat(cues).singleElement().satisfies((AdaptEffectEvent event) ->
        assertThat(event.args().number("radius", 0D)).isEqualTo(3D));
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
