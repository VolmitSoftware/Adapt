package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Blocking, second ability: gravel and sand that fall onto you while you mine land on the shield in
 * your off hand and drop as items instead of burying you.
 */
public final class ShieldProp extends PairAbility<ShieldProp.Config> {
  private static final Id FALLING_BLOCK = Id.minecraft("falling_block");
  private static final long MINUTE = 60_000L;
  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

  public ShieldProp(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sand"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().catchesPerMinuteByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityChangeBlockEvent e) {
    if (e.isCancelled() || !FALLING_BLOCK.equals(e.entity().type()) || e.to() == null || e.to().isAir()) {
      return;
    }
    PlayerRef player = buried(e.block());
    if (player != null) {
      fire(player, null, e.block().center(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    windows.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityChangeBlockEvent e = context(EntityChangeBlockEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long now = System.currentTimeMillis();
    Window window = windows.compute(player.uuid(), (UUID id, Window old) ->
        old == null || old.startedAt() + MINUTE < now ? new Window(now, 0) : old);
    if (window.caught() >= byLevel(getConfig().catchesPerMinuteByLevel, use.level())) {
      return Outcome.MISSED;
    }
    windows.put(player.uuid(), new Window(window.startedAt(), window.caught() + 1));
    e.setCancelled(true);
    e.entity().remove();
    Loc struck = e.entity().location();
    ItemRef drop = AdaptApi.platform().host().items().create(e.to().type(), 1);
    if (drop != null && !drop.isEmpty()) {
      player.world().dropItem(player.location().position(), drop);
    }
    Vec3 look = player.eyeLocation().direction().normalize();
    Loc shield = player.eyeLocation().add(look.x() * 0.5D, 0.3D, look.z() * 0.5D);
    cue(shield, new FxCue(PickaxesDeclarations.CUE_SHIELD_PROP, FxArgs.builder()
            .number("dy", struck.y() - shield.y()).build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx.sound(Sounds.ITEM_SHIELD_BLOCK, 0.5F, 0.9F));
    return Outcome.INSTANT;
  }

  /** A player mining with a shield in the off hand whose feet or head the landing block would fill. */
  private @Nullable PlayerRef buried(BlockRef block) {
    for (PlayerRef player : block.world().players()) {
      Loc at = player.location();
      if (at.blockX() == block.x() && at.blockZ() == block.z()
          && (at.blockY() == block.y() || at.blockY() + 1 == block.y())
          && BlockingShields.isShield(player.inventory().offHand()) && ItemKinds.isPickaxe(player.inventory().mainHand())
          && getActiveLevel(player) > 0) {
        return player;
      }
    }
    return null;
  }

  record Window(long startedAt, int caught) {
  }

  @ConfigDescription("Gravel and sand falling onto you while you mine land on your shield and drop as items.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Falling blocks caught per minute at levels 1, 2 and 3.", impact = "Higher values guard against bigger collapses.")
    int[] catchesPerMinuteByLevel = {4, 8, 16};
  }
}
