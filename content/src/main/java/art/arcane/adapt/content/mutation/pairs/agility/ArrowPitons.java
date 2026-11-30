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
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Ranged, first ability: arrows you shot that stuck in a block are pitons; sneak beside one in the air
 * to hang from it and let go to jump off, and from level 2 the latch pulls the arrow back into your inventory.
 */
public final class ArrowPitons extends PairAbility<ArrowPitons.Config> {
  private static final Id ARROW = Id.minecraft("arrow");
  private final Map<UUID, Integer> used = playerState();
  private final Map<UUID, Boolean> hanging = playerState();

  public ArrowPitons(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().pitonsByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking()) {
      if (hanging.remove(player.uuid()) != null) {
        Vec3 velocity = player.velocity();
        player.setVelocity(velocity.withY(getConfig().jumpVelocity));
        player.setFallDistance(0F);
      }
      return;
    }
    int level = getActiveLevel(player);
    if (player.isOnGround() || level <= 0 || AgilityMoves.latched(player)
        || used.getOrDefault(player.uuid(), 0) >= byLevel(getConfig().pitonsByLevel, level)) {
      return;
    }
    ProjectileRef piton = piton(player);
    if (piton != null) {
      fire(player, null, piton.location(), false, piton);
    }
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
    ProjectileRef piton = context(ProjectileRef.class);
    if (piton == null) {
      return Outcome.MISSED;
    }
    used.merge(player.uuid(), 1, Integer::sum);
    hanging.put(player.uuid(), true);
    if (use.level() >= getConfig().returnFromLevel) {
      ItemRef back = piton.item() == null || piton.item().isEmpty()
          ? AdaptApi.platform().host().items().create(ARROW, 1) : piton.item().copyWithAmount(1);
      piton.remove();
      for (ItemRef left : player.inventory().addItem(back)) {
        player.world().dropItem(player.location().position(), left);
      }
    }
    hang(player, getConfig().holdTicks);
    fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .burst(Particles.CRIT, 4, 0.2D)
        .sound(Sounds.ENTITY_ARROW_HIT, 0.7F, 1.4F);
    return Outcome.INSTANT;
  }

  /** Holds the player in place each tick while they sneak, up to {@code ticksLeft} ticks. */
  private void hang(PlayerRef player, int ticksLeft) {
    if (!player.isOnline() || !hanging.containsKey(player.uuid()) || !player.isSneaking() || ticksLeft <= 0) {
      hanging.remove(player.uuid());
      return;
    }
    player.setVelocity(Vec3.ZERO);
    player.setFallDistance(0F);
    AdaptApi.scheduler().runEntity(player, () -> hang(player, ticksLeft - 1), 1L);
  }

  /** The player's own arrow stuck in a block within reach, or null. */
  private @Nullable ProjectileRef piton(PlayerRef player) {
    double reach = getConfig().reach;
    for (EntityRef nearby : player.nearbyEntities(reach, reach, reach)) {
      if (nearby instanceof ProjectileRef arrow && arrow.isInBlock() && player.uuid().equals(arrow.shooterId())) {
        return arrow;
      }
    }
    return null;
  }

  @ConfigDescription("Your arrows stuck in blocks are pitons to hang from and jump off in the air.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Piton latches per airtime at levels 1, 2 and 3.", impact = "Higher values chain more pitons.")
    int[] pitonsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Level from which a latch pulls the arrow back to you.", impact = "Lower values return arrows sooner.")
    int returnFromLevel = 2;
    @ConfigDoc(value = "How close a stuck arrow must be to latch, in blocks.", impact = "Higher values latch from further away.")
    double reach = 2D;
    @ConfigDoc(value = "Ticks you can hang from one piton.", impact = "Higher values let you hang longer.")
    int holdTicks = 40;
    @ConfigDoc(value = "Upward speed of the jump off a piton, in blocks per tick.", impact = "Higher values jump higher.")
    double jumpVelocity = 0.75D;
  }
}
