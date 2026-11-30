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
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Architect, second ability: sneaking in the air with no wall in reach sets a block from your hotbar
 * beside you for Skyrunner to latch onto; it returns to your inventory when it expires.
 */
public final class PocketHandhold extends PairAbility<PocketHandhold.Config> {
  private static final Id AIR = Id.minecraft("air");
  private final Map<UUID, Integer> used = playerState();
  private final Map<UUID, Long> restUntil = playerState();

  public PocketHandhold(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().handholdsByLevel, level)), 1);
    statLore(v, Format.duration(byLevel(getConfig().restTicksByLevel, level) * 50L, 1), 2);
  }

  /** Runs before Skyrunner's HIGHEST handler, so the block is there for its latch to find. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking() || player.isOnGround() || getActiveLevel(player) <= 0) {
      return;
    }
    Skyrunner sky = AgilityMoves.skyrunner();
    if (AgilityMoves.level(sky, player) <= 0 || sky.latch.findWall(player) != null
        || AgilityMoves.now() < restUntil.getOrDefault(player.uuid(), 0L)
        || used.getOrDefault(player.uuid(), 0) >= byLevel(getConfig().handholdsByLevel, getActiveLevel(player))) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (used.isEmpty() || !player.isOnGround() || used.remove(player.uuid()) == null) {
      return;
    }
    int level = Math.max(1, getActiveLevel(player));
    restUntil.put(player.uuid(), AgilityMoves.now() + byLevel(getConfig().restTicksByLevel, level));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 look = player.location().direction().withY(0D);
    if (look.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    int dx = Math.abs(look.x()) >= Math.abs(look.z()) ? (int) Math.signum(look.x()) : 0;
    int dz = dx == 0 ? (int) Math.signum(look.z()) : 0;
    BlockRef spot = player.world().blockAt(player.location()).relative(dx, 0, dz);
    int slot = handholdSlot(player);
    if (slot < 0 || !spot.isAir() || getActiveBlockPlaceLevel(player, spot.location()) <= 0) {
      return Outcome.MISSED;
    }
    ItemRef stack = player.inventory().item(slot);
    Id type = stack.type();
    spot.setType(type, false);
    if (stack.amount() <= 1) {
      player.inventory().clear(slot);
    } else {
      stack.setAmount(stack.amount() - 1);
      player.inventory().setItem(slot, stack);
    }
    used.merge(player.uuid(), 1, Integer::sum);
    fx(spot.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .burst(Particles.CLOUD, 4, 0.3D)
        .sound(Sounds.BLOCK_STONE_PLACE, 0.7F, 1.2F);
    AdaptApi.scheduler().runAt(spot.location(), () -> expire(player, spot, type), Math.max(1L, getConfig().handholdTicks));
    return Outcome.INSTANT;
  }

  private void expire(PlayerRef player, BlockRef spot, Id type) {
    if (!type.equals(spot.type())) {
      return;
    }
    spot.setType(AIR, false);
    ItemRef back = AdaptApi.platform().host().items().create(type, 1);
    if (player.isOnline()) {
      for (ItemRef left : player.inventory().addItem(back)) {
        player.world().dropItem(player.location().position(), left);
      }
    } else {
      spot.world().dropItem(spot.center().position(), back);
    }
  }

  /** The first hotbar slot holding a full solid block, or -1. */
  private static int handholdSlot(PlayerRef player) {
    ItemOps items = AdaptApi.platform().host().items();
    for (int slot = 0; slot < 9; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && !item.isEmpty() && items.isBlock(item.type()) && items.isOccluding(item.type())) {
        return slot;
      }
    }
    return -1;
  }

  @ConfigDescription("Sneaking in the air with no wall near sets a hotbar block beside you to latch onto.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Handholds per airtime at levels 1, 2 and 3.", impact = "Higher values let one climb set more holds.")
    int[] handholdsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks a handhold stays before it returns to your inventory.", impact = "Higher values leave the hold up longer.")
    long handholdTicks = 100L;
    @ConfigDoc(value = "Ticks after landing from a climb that used handholds before new ones can be set, at levels 1, 2 and 3.", impact = "Higher values space climbs further apart.")
    long[] restTicksByLevel = {400L, 300L, 200L};
  }
}
