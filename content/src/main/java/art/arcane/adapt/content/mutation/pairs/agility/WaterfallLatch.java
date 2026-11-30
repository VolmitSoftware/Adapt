package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Seaborne, second ability: you can latch onto falling water and bubble columns as if they were walls,
 * and those latches do not use up Skyrunner's charges.
 */
public final class WaterfallLatch extends PairAbility<WaterfallLatch.Config> {
  private static final Id WATER = Id.minecraft("water");
  private static final Id BUBBLE_COLUMN = Id.minecraft("bubble_column");
  private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
  private final Map<UUID, Integer> used = playerState();
  private final Map<UUID, Boolean> hanging = playerState();
  private final Map<UUID, Integer> chargesBefore = playerState();

  public WaterfallLatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("water_bucket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().latchesByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    if (e.isSneaking() && getActiveLevel(e.player()) > 0) {
      chargesBefore.put(e.player().uuid(), AgilityMoves.airCharges(e.player()));
    }
  }

  /** Runs after Skyrunner's HIGHEST handler and gives back the charge its high jump took. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking()) {
      if (hanging.remove(player.uuid()) != null) {
        player.setVelocity(player.velocity().withY(getConfig().jumpVelocity));
        player.setFallDistance(0F);
      }
      return;
    }
    Integer before = chargesBefore.remove(player.uuid());
    int level = getActiveLevel(player);
    Skyrunner sky = AgilityMoves.skyrunner();
    if (player.isOnGround() || level <= 0 || AgilityMoves.level(sky, player) <= 0 || sky.latch.findWall(player) != null
        || used.getOrDefault(player.uuid(), 0) >= byLevel(getConfig().latchesByLevel, level) || !besideWater(player)) {
      return;
    }
    fire(player, null, player.location(), false, new Charges(before == null ? 0 : before));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!used.isEmpty() && e.player().isOnGround()) {
      used.remove(e.player().uuid());
      hanging.remove(e.player().uuid());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Charges charges = context(Charges.class);
    int spent = charges == null ? 0 : charges.before() - AgilityMoves.airCharges(player);
    if (spent > 0) {
      AgilityMoves.refundAirCharges(player, spent);
    }
    used.merge(player.uuid(), 1, Integer::sum);
    hanging.put(player.uuid(), true);
    hang(player, getConfig().holdTicks);
    fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .burst(Particles.SPLASH, 8, 0.3D)
        .sound(Sounds.ENTITY_DOLPHIN_SPLASH, 0.6F, 1.2F);
    return Outcome.INSTANT;
  }

  private void hang(PlayerRef player, int ticksLeft) {
    if (!player.isOnline() || !hanging.containsKey(player.uuid()) || !player.isSneaking() || ticksLeft <= 0) {
      hanging.remove(player.uuid());
      return;
    }
    player.setVelocity(Vec3.ZERO);
    player.setFallDistance(0F);
    AdaptApi.scheduler().runEntity(player, () -> hang(player, ticksLeft - 1), 1L);
  }

  private static boolean besideWater(PlayerRef player) {
    BlockRef feet = player.world().blockAt(player.location());
    for (int[] side : SIDES) {
      for (int dy = 0; dy <= 1; dy++) {
        Id type = feet.relative(side[0], dy, side[1]).type();
        if (WATER.equals(type) || BUBBLE_COLUMN.equals(type)) {
          return true;
        }
      }
    }
    return false;
  }

  /** Skyrunner's charges before the sneak. */
  private record Charges(int before) {
  }

  @ConfigDescription("Falling water and bubble columns hold you like walls, without spending Skyrunner charges.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Water latches per airtime at levels 1, 2 and 3.", impact = "Higher values chain more water latches.")
    int[] latchesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks you can hang on one water latch.", impact = "Higher values let you hang longer.")
    int holdTicks = 40;
    @ConfigDoc(value = "Upward speed of the jump off the water, in blocks per tick.", impact = "Higher values jump higher.")
    double jumpVelocity = 0.75D;
  }
}
