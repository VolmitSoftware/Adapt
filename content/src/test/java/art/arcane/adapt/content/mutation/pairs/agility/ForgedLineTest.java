package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.GrapplingLine;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Crafting, second ability: Forged Line reads the line's metal into reach, free hooks and wear. */
class ForgedLineTest {
  private static final double[] REACH = {4D, 6D, 10D, 16D};

  @TempDir
  Path data;

  private SignatureBench bench;
  private ForgedLine forged;
  private boolean mutated;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillCrafting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theMetalOfTheLineSetsReachAndFreeHooks() {
    learn(1);
    int[] free = {0, 0, 1, 2};
    for (int tier = 0; tier <= 3; tier++) {
      hold(tier);

      assertThat(forged.reach(bench.player)).isEqualTo(REACH[tier]);
      assertThat(forged.freeHooks(bench.player)).isEqualTo(free[tier]);
    }
  }

  @Test
  void levelsTwoAndThreeAddOneFreeHookUpToThree() {
    learn(2);
    hold(0);
    assertThat(forged.freeHooks(bench.player)).isEqualTo(1);
    hold(3);
    assertThat(forged.freeHooks(bench.player)).isEqualTo(3);
    learn(3);
    assertThat(forged.freeHooks(bench.player)).isEqualTo(3);
  }

  @Test
  void aRodThatIsNotAGrapplingLineGetsNothing() {
    learn(3);
    bench.player.inventory().setMainHand(art.arcane.adapt.testkit.FakeItem.of("fishing_rod"));

    assertThat(forged.reach(bench.player)).isZero();
    assertThat(forged.freeHooks(bench.player)).isZero();
  }

  @Test
  void aMasterworkLineTakesNoDurability() {
    learn(1);
    CraftingMasterwork masterwork = CraftingGear.masterwork(bench);
    ItemRef plain = hold(2);
    assertThat(forged.skips(bench.player, plain)).isFalse();

    boolean landed = false;
    for (int attempt = 0; attempt < 500 && !landed; attempt++) {
      landed = masterwork.rollCraft(bench.player, plain);
    }

    assertThat(landed).isTrue();
    assertThat(CraftingMasterwork.bonusDurability(plain)).isPositive();
    assertThat(forged.skips(bench.player, plain)).isTrue();
  }

  @Test
  void freeHooksAndRehooksShareOneTotalPerAirtime() {
    learn(3);
    hold(3);
    bench.player.setOnGround(false);

    assertThat(forged.rehooks(bench.player)).isTrue();
    assertThat(forged.takeFreeHook(bench.player)).isTrue();
    assertThat(forged.takeFreeHook(bench.player)).isTrue();
    assertThat(forged.takeFreeHook(bench.player)).isTrue();
    assertThat(forged.takeFreeHook(bench.player)).isFalse();

    bench.player.setOnGround(true);
    AgilityParents.move(bench);
    assertThat(forged.takeFreeHook(bench.player)).isTrue();
  }

  @Test
  void rehookingNeedsLevelThree() {
    learn(2);
    hold(3);

    assertThat(forged.rehooks(bench.player)).isFalse();
    learn(3);
    assertThat(forged.rehooks(bench.player)).isTrue();
  }

  @Test
  void creaturesAreHookedFromLevelTwoAndNotBefore() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 6.5D);
    assertThat(forged.mayHookCreature(bench.player, zombie)).isFalse();

    learn(2);
    assertThat(forged.mayHookCreature(bench.player, zombie)).isTrue();
  }

  @Test
  void aSmallCreatureIsReeledToTheFeetAndTheHookCoolsDown() {
    learn(2);
    hold(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 6.5D);

    forged.started(bench.player, zombie.location().add(0D, zombie.height() * 0.5D, 0D));
    bench.advance(2);

    assertThat(zombie.location().z()).isLessThan(2D);
    assertThat(forged.mayHookCreature(bench.player, zombie)).isFalse();
    bench.advance(121);
    assertThat(forged.mayHookCreature(bench.player, zombie)).isTrue();
  }

  @Test
  void aCreatureWiderThanTheLimitStaysWhereItIs() {
    learn(2);
    forged = bench.handler("agility", "crafting", AbilitySlot.SECOND, ForgedLine.class);
    forged.getConfig().maxPulledWidth = 0.5D;
    hold(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 6.5D);

    forged.started(bench.player, zombie.location().add(0D, zombie.height() * 0.5D, 0D));
    bench.advance(2);

    assertThat(zombie.location().z()).isEqualTo(6.5D);
  }

  @Test
  void aCreatureInAClaimThePlayerCannotInteractWithIsNotHooked() {
    learn(2);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 6.5D);
    Protector claim = new Claim(5D);
    AdaptApi.protection().register(claim);
    try {
      assertThat(forged.mayHookCreature(bench.player, zombie)).isFalse();
    } finally {
      AdaptApi.protection().unregister(claim);
    }
    assertThat(forged.mayHookCreature(bench.player, zombie)).isTrue();
  }

  @Test
  void villagersPetsGolemsMountsAndNamedMobsAreNeverHooked() {
    learn(3);
    AgilityMob villager = AgilityMob.at(bench, "villager", 0.5D, 6.5D);
    villager.trait(EntityTrait.VILLAGER);
    AgilityMob pet = AgilityMob.at(bench, "wolf", 2.5D, 6.5D);
    pet.setTameOwner(UUID.randomUUID());
    AgilityMob golem = AgilityMob.at(bench, "iron_golem", 4.5D, 6.5D);
    golem.trait(EntityTrait.GOLEM);
    AgilityMob horse = AgilityMob.at(bench, "horse", 6.5D, 6.5D);
    horse.trait(EntityTrait.HORSE);
    AgilityMob named = AgilityMob.at(bench, "zombie", 8.5D, 6.5D);
    named.setCustomName("Rex", true);
    AgilityMob boss = AgilityMob.at(bench, "wither", 10.5D, 6.5D);
    boss.trait(EntityTrait.BOSS);

    for (EntityRef target : List.of(villager, pet, golem, horse, named, boss)) {
      assertThat(forged.mayHookCreature(bench.player, (art.arcane.adapt.platform.entity.LivingRef) target))
          .as(target.type().toString()).isFalse();
    }
  }

  private ItemRef hold(int tier) {
    ItemRef line = GrapplingLine.ITEM.create(CustomItem.Plain.INSTANCE);
    if (tier > 0) {
      line.data().set(GrapplingLine.LINE_TIER, tier);
    }
    bench.player.inventory().setMainHand(line);
    return line;
  }

  private void learn(int level) {
    if (!mutated) {
      bench.ability("agility", "crafting", AbilitySlot.SECOND, level);
      mutated = true;
    } else {
      bench.kit.learn("agility", "crafting", AbilitySlot.SECOND, level);
    }
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    forged = bench.handler("agility", "crafting", AbilitySlot.SECOND, ForgedLine.class);
  }

  /** Land past {@code edge} along z that the player may not touch. */
  private static final class Claim implements Protector {
    private final double edge;

    private Claim(double edge) {
      this.edge = edge;
    }

    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.INTERACT || location == null || location.z() < edge;
    }
  }
}
