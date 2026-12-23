package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthSmokePellet;
import art.arcane.adapt.content.adaptation.stealth.upgraded.SmokePellet;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Stealth, second ability: Smoke Hem spends a pellet to lose a mob that spots you unseen. */
class SmokeHemTest {
  @TempDir
  Path data;

  private CraftingBench craft;
  private SmokeHem hem;
  private StealthCore core;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillStealth.class, "stealth");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aMobSpottingYouSpendsAPelletAndLosesYou() {
    learn(1);
    FakeMob zombie = watcher(4.5D);
    zombie.setTarget(craft.bench.player);
    pellets(3);

    assertThat(core.unseenBy(craft.bench.player, zombie)).isTrue();
    craft.bench.advance(2);

    assertThat(count()).isEqualTo(2);
    assertThat(zombie.target()).isNull();
    assertThat(craft.bench.ready(hem)).isFalse();
  }

  @Test
  void aSaveRollsARingOfDarkSmokeOutFromTheFeet() {
    learn(1);
    pellets(1);
    assertThat(smoke()).isZero();

    core.unseenBy(craft.bench.player, watcher(4.5D));
    craft.bench.advance(2);

    assertThat(smoke()).isGreaterThanOrEqualTo(8L);
  }

  private long smoke() {
    return craft.bench.world.blockDisplays().stream()
        .filter((FakeWorld.DisplayRequest part) -> part.block().type().equals(Id.minecraft("black_concrete_powder"))).count();
  }

  @Test
  void noPelletMeansNoSave() {
    learn(1);
    FakeMob zombie = watcher(4.5D);

    assertThat(core.unseenBy(craft.bench.player, zombie)).isFalse();
    assertThat(craft.bench.ready(hem)).isTrue();
  }

  @Test
  void aPlayerSpottingYouTriggersNothing() {
    learn(1);
    pellets(2);
    FakePlayer other = craft.bench.platform.player("Other", 0.5D, 61D, 4.5D);
    other.moveTo(new Loc(craft.bench.world, 0.5D, 61D, 4.5D, 180F, 0F));

    core.unseenBy(craft.bench.player, other);

    assertThat(count()).isEqualTo(2);
    assertThat(craft.bench.ready(hem)).isTrue();
  }

  @Test
  void aMobBeyondSixteenBlocksIsNotSaved() {
    learn(1);
    pellets(1);
    FakeMob far = watcher(20.5D);

    assertThat(core.unseenBy(craft.bench.player, far)).isFalse();
    assertThat(count()).isEqualTo(1);
  }

  @Test
  void aSecondSpotterDuringTheCooldownSeesYou() {
    learn(1);
    pellets(3);
    FakeMob first = watcher(4.5D);
    FakeMob second = watcher(6.5D);

    assertThat(core.unseenBy(craft.bench.player, first)).isTrue();
    assertThat(core.unseenBy(craft.bench.player, second)).isFalse();
    assertThat(count()).isEqualTo(2);
  }

  @Test
  void theCooldownShortensWithLevel() {
    learn(1);
    long one = hem.cooldownMillis(1);
    long two = hem.cooldownMillis(2);
    long three = hem.cooldownMillis(3);
    StatLines lines = new StatLines();
    hem.addSignatureStats(3, lines);

    assertThat(one).isEqualTo(20_000L);
    assertThat(two).isEqualTo(14_000L);
    assertThat(three).isEqualTo(8_000L);
    assertThat(lines.lines().get(0)).contains("8");
    assertThat(lines.lines().get(1)).contains("16");
  }

  @Test
  void theAbilityTeachesThePelletRecipeToThoseWhoLackPhantomDecoy() {
    assertThat(StealthSmokePellet.recipeUnlocked(craft.bench.player)).isFalse();

    learn(1);

    assertThat(StealthSmokePellet.recipeUnlocked(craft.bench.player)).isTrue();
  }

  private void learn(int level) {
    hem = craft.ability(AbilitySlot.SECOND, level, SmokeHem.class);
    core = craft.learn("stealth", "stealth/silent_step", 1, StealthCore.class);
    craft.bench.player.setSneaking(true);
  }

  private FakeMob watcher(double z) {
    FakeMob mob = FakeMob.at(craft.bench.world, Id.minecraft("zombie"), 0.5D, 61D, z);
    mob.trait(EntityTrait.MONSTER);
    mob.moveTo(new Loc(craft.bench.world, 0.5D, 61D, z, 180F, 0F));
    return mob;
  }

  private void pellets(int amount) {
    craft.bench.player.inventory().addItem(SmokePellet.ITEM.create(amount));
  }

  private int count() {
    int total = 0;
    for (int slot = 0; slot < craft.bench.player.inventory().size(); slot++) {
      ItemRef stack = craft.bench.player.inventory().item(slot);
      total += stack != null && SmokePellet.ITEM.is(stack) ? stack.amount() : 0;
    }
    return total;
  }
}
