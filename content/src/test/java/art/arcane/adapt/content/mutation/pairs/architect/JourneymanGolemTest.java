package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Plan;
import art.arcane.adapt.content.item.ChalkWandItem.Plane;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Golemancy, second ability: Journeyman Golem lays a chalk guide or a template from its chest. */
class JourneymanGolemTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private GolemancyFixture golems;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "golemancy", SkillGolemancy.class);
    golems = new GolemancyFixture(rig.bench);
    rig.bench.platform.items().hardness("stone", 1.5F, 6F).hardness("obsidian", 50F, 1200F);
  }

  @AfterEach
  void stop() {
    golems.close();
    rig.close();
  }

  @Test
  void aGolemFillsAChalkGuideFromItsChestOneItemPerBlock() {
    JourneymanGolem journeyman = learn(1);
    RigMob golem = golems.golem(4, 4);
    FakeContainer chest = golems.chest(golem, 8, 8);
    chest.addItem(new FakeItem(STONE, 64));
    guide();

    order(golem);
    rig.bench.advance(400);

    int laid = count(STONE);
    assertThat(laid).isGreaterThan(0);
    assertThat(64 - held(chest)).isEqualTo(laid);
    assertThat(journeyman.perSecond(1)).isEqualTo(2D);
  }

  @Test
  void aGolemStampsAMasonsTemplateWhereItWasSetDown() {
    learn(1);
    rig.bench.upgrade("architect", Skyhook.class, 1);
    RigMob golem = golems.golem(4, 4);
    FakeContainer chest = golems.chest(golem, 8, 8);
    chest.addItem(new FakeItem(STONE, 64));
    ItemRef template = template();
    rig.bench.player.holding(template);
    BlockRef floor = rig.block(4, Y, 6, "obsidian");
    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, template, floor,
        BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));

    order(golem);
    rig.bench.advance(400);

    assertThat(count(STONE)).isEqualTo(3);
    assertThat(64 - held(chest)).isEqualTo(3);
  }

  @Test
  void aTemplateNeverSetDownMakesNoJob() {
    learn(1);
    rig.bench.upgrade("architect", Skyhook.class, 1);
    RigMob golem = golems.golem(4, 4);
    golems.chest(golem, 8, 8).addItem(new FakeItem(STONE, 64));
    rig.bench.player.holding(template());

    order(golem);
    rig.bench.advance(400);

    assertThat(count(STONE)).isZero();
  }

  @Test
  void anEmptyChestStopsTheJobAndTellsYou() {
    learn(1);
    RigMob golem = golems.golem(4, 4);
    FakeContainer chest = golems.chest(golem, 8, 8);
    chest.addItem(new FakeItem(STONE, 2));
    guide();

    order(golem);
    rig.bench.advance(600);

    assertThat(count(STONE)).isEqualTo(2);
    assertThat(held(chest)).isZero();
    assertThat(rig.bench.player.actionBars()).isNotEmpty();
  }

  @Test
  void aGolemWithNoChestAndNoCargoRefusesTheJob() {
    learn(1);
    RigMob golem = golems.golem(4, 4);
    rig.bench.player.inventory().setOffHand(new FakeItem(STONE, 64));
    guide();

    order(golem);
    rig.bench.advance(200);

    assertThat(count(STONE)).isZero();
    assertThat(rig.bench.player.actionBars()).isNotEmpty();
  }

  @Test
  void theJobWaitsWhenYouWalkFarAndResumesWhenYouReturn() {
    learn(1);
    RigMob golem = golems.golem(4, 4);
    golems.chest(golem, 8, 8).addItem(new FakeItem(STONE, 64));
    guide();
    Loc home = rig.bench.player.location();
    order(golem);
    rig.bench.advance(40);
    int before = count(STONE);

    rig.bench.player.moveTo(new Loc(rig.bench.world, 500D, Y, 500D));
    rig.bench.advance(200);
    int away = count(STONE);
    rig.bench.player.moveTo(home);
    rig.bench.advance(400);

    assertThat(away).isEqualTo(before);
    assertThat(count(STONE)).isGreaterThan(away);
  }

  @Test
  void aClaimRefusingPlacementKeepsTheBlocksOffTheLand() {
    learn(1);
    RigMob golem = golems.golem(4, 4);
    FakeContainer chest = golems.chest(golem, 8, 8);
    chest.addItem(new FakeItem(STONE, 64));
    guide();
    Protector claim = new Protector() {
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
        return check != ProtectionCheck.BLOCK_PLACE;
      }
    };
    art.arcane.adapt.api.AdaptApi.protection().register(claim);
    try {
      order(golem);
      rig.bench.advance(400);
    } finally {
      art.arcane.adapt.api.AdaptApi.protection().unregister(claim);
    }

    assertThat(count(STONE)).isZero();
    assertThat(held(chest)).isEqualTo(64);
  }

  @Test
  void theLevelsRaiseRateJobSizeAndCrew() {
    JourneymanGolem low = learn(1);
    int lowRate = (int) low.perSecond(1);
    int lowJob = low.maxJob(1);
    int lowCrew = low.builders(1);
    rig.bench.kit.learn("architect", "golemancy", AbilitySlot.SECOND, 3);

    assertThat(lowRate).isEqualTo(2);
    assertThat(low.perSecond(3)).isEqualTo(8D);
    assertThat(lowJob).isEqualTo(512);
    assertThat(low.maxJob(3)).isEqualTo(8_192);
    assertThat(lowCrew).isEqualTo(1);
    assertThat(low.builders(3)).isEqualTo(3);
  }

  @Test
  void aSecondGolemIsTurnedAwayWhileTheCrewIsFull() {
    learn(1);
    RigMob first = golems.golem(4, 4);
    RigMob second = golems.golem(6, 4);
    golems.chest(first, 8, 8).addItem(new FakeItem(STONE, 64));
    golems.chest(second, 9, 8).addItem(new FakeItem(STONE, 64));
    guide();
    order(first);
    rig.bench.advance(20);
    int before = count(STONE);

    order(second);
    rig.bench.advance(20);

    assertThat(rig.bench.player.actionBars()).isNotEmpty();
    assertThat(count(STONE) - before).isLessThanOrEqualTo(2);
  }

  @Test
  void aJobCarriesOnAfterARestart() {
    learn(1);
    RigMob golem = golems.golem(4, 4);
    golems.chest(golem, 8, 8).addItem(new FakeItem(STONE, 64));
    guide();
    order(golem);
    rig.bench.advance(40);
    int before = count(STONE);

    rig.bench.restart();
    rig.bench.advance(400);

    assertThat(before).isGreaterThan(0);
    assertThat(count(STONE)).isGreaterThan(before);
  }

  private JourneymanGolem learn(int level) {
    JourneymanGolem journeyman = rig.learn(AbilitySlot.SECOND, level, JourneymanGolem.class);
    rig.adaptation("architect", ArchitectChalkLine.class, 1);
    rig.bench.upgrade("architect", MasterBuilder.class, 1);
    return journeyman;
  }

  /** A line guide over the bench floor, held in the main hand. */
  private void guide() {
    ItemRef wand = ChalkWandItem.create(Mode.LINE);
    ChalkWandItem.writePlan(wand, new Plan(rig.bench.world.uid(), List.of(new Point(2, Y, 3), new Point(6, Y, 3)), Plane.XZ));
    rig.bench.player.holding(wand);
  }

  private ItemRef template() {
    for (int x = 10; x <= 12; x++) {
      rig.block(x, Y + 1, 10, "stone");
    }
    MasonsTemplate.Data copied = new MasonsTemplate.Data();
    copied.pattern = ArchitectPattern.copy(rig.bench.world, 10, Y + 1, 10, 12, Y + 1, 10);
    for (int x = 10; x <= 12; x++) {
      rig.block(x, Y + 1, 10, "air");
    }
    return MasonsTemplate.find().create(copied);
  }

  private void order(RigMob golem) {
    rig.bench.adapt.post(new PlayerInteractEntityEvent(rig.bench.player, golem, Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));
  }

  private int count(Id type) {
    int found = 0;
    for (int x = -2; x <= 20; x++) {
      for (int y = Y - 1; y <= Y + 6; y++) {
        for (int z = -2; z <= 20; z++) {
          BlockRef block = rig.bench.world.blockAt(x, y, z);
          found += block.type().equals(type) && !(y == Y - 1) ? 1 : 0;
        }
      }
    }
    return found;
  }

  private static int held(FakeContainer chest) {
    int sum = 0;
    for (ItemRef item : chest.contents()) {
      sum += item == null || item.isEmpty() ? 0 : item.amount();
    }
    return sum;
  }
}
