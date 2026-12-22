package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static art.arcane.adapt.content.mutation.pairs.stealth.StealthBrewKit.BLINDNESS;
import static art.arcane.adapt.content.mutation.pairs.stealth.StealthBrewKit.WEAKNESS;
import static art.arcane.adapt.content.mutation.pairs.stealth.StealthBrewKit.WITHER;
import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Brewing, third ability: Cataract blinds a creature to you for as long as your own brew holds it. */
class CataractTest {
  private static final Id DARKNESS = Id.minecraft("darkness");
  private static final Id NAUSEA = Id.minecraft("nausea");

  @TempDir
  Path data;

  private SignatureBench bench;
  private StealthBrewKit kit;
  private Cataract cataract;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillBrewing.class));
    kit = new StealthBrewKit(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void yourOwnBlindnessSplashLetsAHeadOnCreatureLoseYou() {
    learn(1);
    StealthPairMob mob = facing(3D);
    assertThat(StealthKit.unseenBy(bench.player, mob)).as("it watches you").isFalse();

    splash(bench.player, mob, EffectInstance.of(BLINDNESS, 600, 0));

    assertThat(cataract.blinded(mob.uuid(), bench.player.uuid())).isTrue();
    assertThat(StealthKit.unseenBy(bench.player, mob)).isTrue();
    assertThat(PairTests.target(bench, mob, bench.player).isCancelled()).as("it cannot pick you").isTrue();
  }

  @Test
  void darknessAndNauseaStartTheWindowToo() {
    learn(1);
    StealthPairMob dark = facing(3D);
    StealthPairMob sick = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 3D);

    splash(bench.player, dark, EffectInstance.of(DARKNESS, 600, 0));
    splash(bench.player, sick, EffectInstance.of(NAUSEA, 600, 0));

    assertThat(cataract.blinded(dark.uuid(), bench.player.uuid())).isTrue();
    assertThat(cataract.blinded(sick.uuid(), bench.player.uuid())).isTrue();
  }

  @Test
  void aWitchsAnotherPlayersAndAWeaknessBrewDoNotStartIt() {
    learn(1);
    FakePlayer other = bench.platform.player("Other", 9D, SignatureBench.Y, 0.5D);
    StealthPairMob witchTarget = facing(3D);
    StealthPairMob otherTarget = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 3D);
    StealthPairMob weak = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, -3D);
    StealthPairMob witch = StealthPairMob.at(bench.world, 8D, SignatureBench.Y, 0.5D, "witch");

    splash(witch, witchTarget, EffectInstance.of(BLINDNESS, 600, 0));
    splash(other, otherTarget, EffectInstance.of(BLINDNESS, 600, 0));
    splash(bench.player, weak, EffectInstance.of(WEAKNESS, 600, 0));

    assertThat(cataract.blinded(witchTarget.uuid(), bench.player.uuid())).isFalse();
    assertThat(cataract.blinded(otherTarget.uuid(), bench.player.uuid())).isFalse();
    assertThat(cataract.blinded(weak.uuid(), bench.player.uuid())).isFalse();
  }

  @Test
  void aLingeringCloudOfYoursStartsIt() {
    learn(1);
    StealthPairMob mob = facing(3D);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), mob.location()));

    bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, bench.player, null,
        List.of(EffectInstance.of(BLINDNESS, 300, 0)), List.of(mob)));

    assertThat(cataract.blinded(mob.uuid(), bench.player.uuid())).isTrue();
  }

  @Test
  void aBandolierDoseStartsIt() {
    learn(1);
    StealthPairMob mob = facing(3D);

    BrewingDoses.doseTarget(cataract, bench.player, mob, List.of(EffectInstance.of(BLINDNESS, 300, 0)));

    assertThat(cataract.blinded(mob.uuid(), bench.player.uuid())).isTrue();
  }

  @Test
  void aCoatedAmbushBurstStartsItOnEveryCreatureItReaches() {
    learn(1);
    bench.kit.learn("stealth", "brewing", AbilitySlot.FIRST, 1);
    StealthPairMob target = PairTests.mob(bench);
    StealthPairMob neighbour = StealthPairMob.at(bench.world, 4D, SignatureBench.Y, 0.5D);
    bench.player.inventory().setItem(0, kit.potion("potion", EffectInstance.of(BLINDNESS, 200, 0)));
    PairTests.unseen(bench);

    bench.kit.hit(bench.player, target, 1D, false);

    assertThat(cataract.blinded(target.uuid(), bench.player.uuid())).isTrue();
    assertThat(cataract.blinded(neighbour.uuid(), bench.player.uuid())).isTrue();
  }

  @Test
  void aHitOnItStaysUnseenWhateverWayItFacesAndDoesNotGiveYouAway() {
    learn(1);
    StealthPairMob mob = facing(3D);
    splash(bench.player, mob, EffectInstance.of(BLINDNESS, 600, 0));

    bench.kit.hit(bench.player, mob, 1D, false);

    assertThat(StealthKit.unseenBy(bench.player, mob)).isTrue();
    assertThat(StealthCore.isQuietHit(bench.player.uuid(), mob.uuid())).isTrue();
  }

  @Test
  void theWindowStopsAtTheLevelsCapAndEachDecayAddsOneSecond() {
    learn(1);
    StealthPairMob plain = facing(3D);
    StealthPairMob decayed = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 3D);

    splash(bench.player, plain, EffectInstance.of(BLINDNESS, 600, 0));
    splash(bench.player, decayed, EffectInstance.of(BLINDNESS, 600, 0), EffectInstance.of(WITHER, 200, 0));
    kit.pass(99);
    assertThat(cataract.blinded(plain.uuid(), bench.player.uuid())).as("5 s cap, tick 99").isTrue();
    kit.pass(2);
    assertThat(cataract.blinded(plain.uuid(), bench.player.uuid())).as("tick 101").isFalse();
    assertThat(cataract.blinded(decayed.uuid(), bench.player.uuid())).as("Decay adds 1 s").isTrue();
    kit.pass(20);
    assertThat(cataract.blinded(decayed.uuid(), bench.player.uuid())).isFalse();
  }

  @Test
  void aShortBrewKeepsTheWindowShort() {
    learn(3);
    StealthPairMob mob = facing(3D);

    splash(bench.player, mob, EffectInstance.of(BLINDNESS, 40, 0));
    kit.pass(45);

    assertThat(cataract.blinded(mob.uuid(), bench.player.uuid())).isFalse();
  }

  @Test
  void aHigherLevelOpensAWiderWindow() {
    learn(3);
    StealthPairMob mob = facing(3D);

    splash(bench.player, mob, EffectInstance.of(BLINDNESS, 600, 0));
    kit.pass(170);

    assertThat(cataract.blinded(mob.uuid(), bench.player.uuid())).as("9 s at level 3").isTrue();
    kit.pass(15);
    assertThat(cataract.blinded(mob.uuid(), bench.player.uuid())).isFalse();
  }

  @Test
  void aCreatureCannotGetAnotherWindowForTwentySecondsAfterOne() {
    learn(1);
    StealthPairMob mob = facing(3D);
    splash(bench.player, mob, EffectInstance.of(BLINDNESS, 600, 0));
    kit.pass(101);
    cataract.onTick();

    splash(bench.player, mob, EffectInstance.of(BLINDNESS, 600, 0));
    assertThat(cataract.blinded(mob.uuid(), bench.player.uuid())).as("inside the lockout").isFalse();

    kit.pass(380);
    splash(bench.player, mob, EffectInstance.of(BLINDNESS, 600, 0));
    assertThat(cataract.blinded(mob.uuid(), bench.player.uuid())).as("still inside, 19 s on").isFalse();
    kit.pass(40);
    splash(bench.player, mob, EffectInstance.of(BLINDNESS, 600, 0));
    assertThat(cataract.blinded(mob.uuid(), bench.player.uuid())).as("lockout over").isTrue();
  }

  @Test
  void aPlayerHitByYourBrewGetsOnlyTheVanillaEffect() {
    learn(1);
    FakePlayer other = bench.platform.player("Other", 3D, SignatureBench.Y, 0.5D);

    splash(bench.player, other, EffectInstance.of(BLINDNESS, 600, 0));

    assertThat(cataract.blinded(other.uuid(), bench.player.uuid())).isFalse();
    assertThat(StealthKit.unseenBy(bench.player, other)).isFalse();
  }

  @Test
  void wardensAndPhantomsIgnoreIt() {
    learn(1);
    StealthPairMob phantom = StealthPairMob.at(bench.world, 3D, SignatureBench.Y, 0.5D, "phantom");
    StealthPairMob warden = StealthPairMob.at(bench.world, 0.5D, SignatureBench.Y, 3D, "warden");

    splash(bench.player, phantom, EffectInstance.of(BLINDNESS, 600, 0));
    splash(bench.player, warden, EffectInstance.of(BLINDNESS, 600, 0));

    assertThat(StealthKit.unseenBy(bench.player, phantom)).isFalse();
    assertThat(StealthKit.unseenBy(bench.player, warden)).isFalse();
  }

  @Test
  void aKillEndsItAndItLeavesNoMarkBehind() {
    learn(1);
    StealthPairMob mob = facing(3D);
    splash(bench.player, mob, EffectInstance.of(BLINDNESS, 600, 0));

    PairTests.kill(bench, mob);

    assertThat(cataract.blinded(mob.uuid(), bench.player.uuid())).isFalse();
  }

  private void learn(int level) {
    bench.ability("stealth", "brewing", AbilitySlot.THIRD, level);
    cataract = bench.handler("stealth", "brewing", AbilitySlot.THIRD, Cataract.class);
  }

  /** A mob {@code x} blocks east of the bench player that looks straight at it. */
  private StealthPairMob facing(double x) {
    return PairTests.watcher(bench, x);
  }

  /** {@code thrower}'s splash of {@code effects} breaks on {@code hit}. */
  private void splash(EntityRef thrower, LivingRef hit, EffectInstance... effects) {
    ItemRef bottle = kit.potion("splash_potion", effects);
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    affected.put(hit, 1D);
    bench.adapt.post(new PotionSplashEvent(kit.thrown(bottle, hit.location(), (LivingRef) thrower), bottle,
        Brews.effects(bottle), affected));
  }
}
