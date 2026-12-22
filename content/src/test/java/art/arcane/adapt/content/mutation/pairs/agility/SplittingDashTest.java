package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Axes, first ability: Splitting Dash cleaves creatures an axe dash passes. */
class SplittingDashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAxeDashCleavesTwoCreaturesAtTheFirstLevel() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_axe"));
    List<AgilityMob> crowd = List.of(AgilityMob.at(bench, "zombie", 0.5D, 1.5D), AgilityMob.at(bench, "zombie", 1.5D, 0.5D),
        AgilityMob.at(bench, "zombie", -0.5D, 0.5D));

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(crowd.stream().filter((AgilityMob mob) -> mob.damageTaken() > 0D).count()).isEqualTo(2L);
  }

  @Test
  void aDashWithoutAnAxeCleavesNothing() {
    learn(3);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aTopLevelDashCleavesFourAtAFullShare() {
    learn(3);
    bench.player.holding(FakeItem.of("iron_axe"));
    List<AgilityMob> crowd = List.of(AgilityMob.at(bench, "zombie", 0.5D, 1.5D), AgilityMob.at(bench, "zombie", 1.5D, 0.5D),
        AgilityMob.at(bench, "zombie", -0.5D, 0.5D), AgilityMob.at(bench, "zombie", 0.5D, -0.5D),
        AgilityMob.at(bench, "zombie", 1.0D, 1.0D));
    bench.player.setAttributeBase(art.arcane.adapt.api.attribute.Attributes.ATTACK_DAMAGE, 8D);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(crowd.stream().filter((AgilityMob mob) -> mob.damageTaken() > 0D).count()).isEqualTo(4L);
    assertThat(crowd.stream().mapToDouble(AgilityMob::damageTaken).max().orElse(0D)).isCloseTo(8D, within(1.0E-9D));
  }

  @Test
  void aDashCracksTheArmorOfEachCreatureItCleaves() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_axe"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 1.5D);
    double before = art.arcane.adapt.api.attribute.AdaptAttributeService.get().value(zombie, art.arcane.adapt.api.attribute.Attributes.ARMOR);

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(art.arcane.adapt.api.attribute.AdaptAttributeService.get().value(zombie, art.arcane.adapt.api.attribute.Attributes.ARMOR))
        .isCloseTo(before - 2D, within(1.0E-9D));
  }

  @Test
  void aPlayerInAProtectedRegionIsNotCleaved() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_axe"));
    FakePlayer victim = bench.platform.player("Victim", 0.5D, SignatureBench.Y, 1.5D);
    double health = victim.health();
    Protector noPvp = new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef target, Id adaptation) {
        return check != ProtectionCheck.PVP;
      }
    };
    AdaptApi.protection().register(noPvp);
    try {
      AgilityParents.sprintJump(bench);
      AgilityParents.leftClickAir(bench);
    } finally {
      AdaptApi.protection().unregister(noPvp);
    }

    assertThat(victim.health()).isEqualTo(health);
  }

  @Test
  void anAirborneClickWithAChargeDashesAndTheAxeStaysInHand() {
    learn(1);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
    bench.upgrade("axes", Worldsplitter.class, 1);
    bench.player.holding(FakeItem.tool("iron_axe", 250));

    AgilityParents.sprintJump(bench);
    click();

    assertThat(thrownAxe()).isNull();
    assertThat(bench.player.inventory().mainHand().type().path()).isEqualTo("iron_axe");
  }

  @Test
  void anAirborneClickWithNoChargeThrowsTheAxe() {
    learn(1);
    bench.upgrade("axes", Worldsplitter.class, 1);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.player.setOnGround(false);

    click();

    assertThat(thrownAxe()).isNotNull();
  }

  @Test
  void aGroundedClickThrowsTheAxe() {
    learn(1);
    bench.upgrade("axes", Worldsplitter.class, 1);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.player.setOnGround(true);

    click();

    assertThat(thrownAxe()).isNotNull();
  }

  private void click() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.advance(1);
  }

  private ProjectileRef thrownAxe() {
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && ball.isValid() && bench.player.uuid().equals(ball.shooterId())) {
        return ball;
      }
    }
    return null;
  }

  private void learn(int level) {
    bench.ability("agility", "axes", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
