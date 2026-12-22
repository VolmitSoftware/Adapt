package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Enchanting, third ability: a book bound into your lectern enchants the hall around it. */
class InscribedHallsTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");

  @TempDir
  Path data;

  private ArchitectRig rig;
  private OwnedWorld owned;
  private InscribedHalls halls;
  private BlockRef lectern;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "enchanting", SkillEnchanting.class);
    owned = new OwnedWorld();
    for (int x = 9; x <= 13; x++) {
      for (int y = Y - 1; y <= Y + 2; y++) {
        for (int z = 9; z <= 13; z++) {
          boolean inside = x >= 10 && x <= 12 && y >= Y && y <= Y + 1 && z >= 10 && z <= 12;
          if (!inside) {
            owned.own(rig.block(x, y, z, "stone"), rig.bench.player);
          }
        }
      }
    }
    lectern = rig.block(12, Y, 12, "lectern");
    owned.own(lectern, rig.bench.player);
    rig.bench.player.moveTo(new Loc(rig.bench.world, 10.5D, Y, 10.5D));
  }

  @AfterEach
  void stop() {
    owned.close();
    rig.close();
  }

  private static FakeItem book(String enchant, int level) {
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft(enchant), level);
    return book;
  }

  private PlayerInteractEvent bind(int level, ItemRef book) {
    halls = rig.learn(AbilitySlot.THIRD, level, InscribedHalls.class);
    return bindAgain(book);
  }

  private PlayerInteractEvent bindAgain(ItemRef book) {
    FakePlayer player = rig.bench.player;
    player.setSneaking(true);
    player.inventory().setMainHand(book);
    PlayerInteractEvent e = rig.bench.adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        book, lectern, BlockFace.UP, new Vec3(0.5D, 1D, 0.5D), UseResult.DEFAULT, UseResult.DEFAULT));
    rig.bench.advance(2);
    player.setSneaking(false);
    return e;
  }

  private void pulse() {
    halls.onTick();
    rig.bench.advance(2);
  }

  @Test
  void boundProtectionGivesTheOwnerResistanceInsideAndTakesTheBook() {
    PlayerInteractEvent e = bind(1, book("protection", 4));
    pulse();

    assertThat(e.useBlock()).isEqualTo(UseResult.DENY);
    assertThat(rig.bench.player.inventory().mainHand() == null || rig.bench.player.inventory().mainHand().isEmpty()).isTrue();
    assertThat(rig.bench.player.effect(RESISTANCE)).isNotNull();
    assertThat(rig.bench.player.effect(RESISTANCE).amplifier()).isEqualTo(1);
  }

  @Test
  void aPlayerWithoutBuildRightsGetsNothingInsideTheHall() {
    bind(1, book("efficiency", 5));
    FakePlayer stranger = rig.bench.platform.player("Stranger", 11.5D, Y, 10.5D);
    rig.bench.platform.protection().deny(true);
    pulse();

    assertThat(stranger.hasEffect(Id.minecraft("haste"))).isFalse();
    assertThat(rig.bench.player.effect(Id.minecraft("haste")).amplifier()).isEqualTo(1);

    rig.bench.platform.protection().deny(false);
    pulse();
    assertThat(stranger.hasEffect(Id.minecraft("haste"))).isTrue();
  }

  @Test
  void blastProtectionSparesOwnedBlocksFromACreeperButNotFromPlayerTnt() {
    bind(1, book("blast_protection", 4));
    BlockRef wall = rig.bench.world.blockAt(9, Y, 11);
    FakeLiving creeper = rig.bench.world.add(new FakeLiving(Id.minecraft("creeper"), new Loc(rig.bench.world, 11.5D, Y, 11.5D)));
    FakeEntity tnt = rig.bench.world.add(new FakeEntity(Id.minecraft("tnt"), new Loc(rig.bench.world, 11.5D, Y, 11.5D)));
    tnt.setResponsibleEntity(rig.bench.player);

    EntityExplodeEvent mob = rig.bench.adapt.post(new EntityExplodeEvent(creeper, creeper.location(), new ArrayList<>(List.of(wall)), 1F));
    EntityExplodeEvent lit = rig.bench.adapt.post(new EntityExplodeEvent(tnt, tnt.location(), new ArrayList<>(List.of(wall)), 1F));

    assertThat(mob.blocks()).isEmpty();
    assertThat(lit.blocks()).containsExactly(wall);
  }

  @Test
  void thornsWallsHurtHostilesThatTouchThemAndTheirKillsDropNothing() {
    bind(1, book("thorns", 3));
    FakeLiving zombie = rig.zombie(10.5D, Y, 11.5D);
    double before = zombie.health();
    pulse();

    assertThat(zombie.health()).isLessThan(before);
    EntityDeathEvent death = rig.bench.adapt.post(new EntityDeathEvent(zombie, null, null, null, DamageCause.THORNS,
        new ArrayList<>(List.of(FakeItem.of("rotten_flesh"))), 5));
    assertThat(death.drops()).isEmpty();
    assertThat(death.droppedExp()).isZero();
  }

  @Test
  void theRoomIsCheckedAgainOnlyWhenAShellBlockChanges() {
    bind(1, book("protection", 1));
    BlockRef wall = rig.block(9, Y, 11, "air");
    rig.bench.player.removeEffect(RESISTANCE);
    pulse();
    assertThat(rig.bench.player.hasEffect(RESISTANCE)).as("no timer rechecks the room").isTrue();

    rig.bench.adapt.post(new BlockBreakEvent(rig.bench.player, wall, true, 0));
    rig.bench.advance(2);
    rig.bench.player.removeEffect(RESISTANCE);
    pulse();
    assertThat(rig.bench.player.hasEffect(RESISTANCE)).as("the opened room no longer counts").isFalse();
  }

  @Test
  void breakingTheLecternDropsTheBookOnce() {
    bind(1, book("protection", 2));

    rig.bench.breakBlock(lectern);
    rig.bench.breakBlock(lectern);

    assertThat(rig.bench.count(ENCHANTED_BOOK)).isEqualTo(1);
  }

  @Test
  void aHallTooBigForTheLevelIsRefusedAndKeepsTheBook() {
    halls = rig.learn(AbilitySlot.THIRD, 1, InscribedHalls.class);
    halls.getConfig().hallWidthByLevel = new int[]{2, 2, 2};
    bindAgain(book("protection", 2));

    assertThat(rig.bench.player.inventory().mainHand().type()).isEqualTo(ENCHANTED_BOOK);
  }

  @Test
  void moreBooksFitOneHallAtHigherLevels() {
    bind(1, book("protection", 2));
    bindAgain(book("fire_protection", 1));
    assertThat(rig.bench.player.inventory().mainHand().type()).as("level 1 holds one book").isEqualTo(ENCHANTED_BOOK);

    rig.bench.kit.learn("architect", "enchanting", AbilitySlot.THIRD, 2);
    rig.bench.advance(2);
    bindAgain(book("fire_protection", 1));
    pulse();
    assertThat(rig.bench.player.hasEffect(Id.minecraft("fire_resistance"))).isTrue();
  }

  @Test
  void anotherPlayersLecternBindsNothing() {
    PlayerRef stranger = rig.bench.platform.player("Stranger", 30.5D, Y, 30.5D);
    owned.own(lectern, stranger);
    bind(1, book("protection", 4));

    assertThat(rig.bench.player.inventory().mainHand().type()).isEqualTo(ENCHANTED_BOOK);
  }
}
